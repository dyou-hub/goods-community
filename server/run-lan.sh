#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

interface_ipv4() {
    ifconfig "$1" 2>/dev/null | awk '
        $1 == "inet" && $2 !~ /^(127|169[.]254)[.]/ { print $2; exit }
    '
}

detect_ipv4() {
    local interface address
    interface="$(route -n get default 2>/dev/null | awk '/interface:/ {print $2; exit}' || true)"
    case "$interface" in
        en[0-9]*|bridge[0-9]*)
            address="$(interface_ipv4 "$interface" || true)"
            if [[ -n "$address" ]]; then
                printf '%s\n' "$address"
                return
            fi
            ;;
    esac
    for interface in $(ifconfig -l); do
        case "$interface" in
            en[0-9]*|bridge[0-9]*)
                address="$(interface_ipv4 "$interface" || true)"
                if [[ -n "$address" ]]; then
                    printf '%s\n' "$address"
                    return
                fi
                ;;
        esac
    done
}

host=""
mode="serve"
for argument in "$@"; do
    case "$argument" in
        --address) mode="address" ;;
        --prepare) mode="prepare" ;;
        --help|-h)
            printf '用法：./run-lan.sh [Mac 局域网 IPv4] [--address | --prepare]\n'
            exit 0
            ;;
        *)
            if [[ -n "$host" || ! "$argument" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
                printf '无法识别参数：%s\n' "$argument" >&2
                exit 1
            fi
            host="$argument"
            ;;
    esac
done
host="${host:-$(detect_ipv4)}"
if [[ -z "$host" ]]; then
    echo "未找到局域网 IPv4。请先连接 Wi-Fi，或在命令后指定 Mac 的 IPv4。" >&2
    exit 1
fi

port="${GOODS_PORT:-8443}"
python="${GOODS_PYTHON:-python3}"
if [[ -x .venv/bin/python && -z "${GOODS_PYTHON:-}" ]]; then
    python=".venv/bin/python"
fi

"$python" - "$host" "$port" "$mode" <<'CHECK'
import errno
import ipaddress
import socket
import sys

host, port_text, mode = sys.argv[1:]
try:
    ipaddress.IPv4Address(host)
    port = int(port_text)
    if not port_text.isascii() or not port_text.isdecimal() or not 1 <= port <= 65535:
        raise ValueError
except ValueError:
    sys.exit(f"无效的 IPv4 地址或 TCP 端口：{host}:{port_text}")

if mode == "serve":
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as listener:
        listener.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        try:
            listener.bind((host, port))
        except OSError as error:
            if error.errno == errno.EADDRINUSE:
                sys.exit(
                    f"{host}:{port} 已被占用。如果服务器已在另一个终端运行，请到那里查看日志，"
                    "或按 Ctrl+C 停止后在当前终端重新启动。"
                )
            if error.errno == errno.EADDRNOTAVAIL:
                sys.exit(f"{host} 不是 Mac 当前可用的地址。换过网络时，请直接运行 ./run-lan.sh。")
            sys.exit(f"无法监听 {host}:{port}：{error.strerror}")
CHECK

if [[ "$mode" == "address" ]]; then
    printf '%s\n' "$host"
    exit 0
fi

umask 077
tls="data/tls/signed/$host"
"$python" scripts/prepare_lan_tls.py "$host"
cert="$tls/lan_cert.pem"
key="$tls/lan_key.pem"

printf 'API: https://%s:%s/api/v1/\n证书: %s/%s\n' "$host" "$port" "$PWD" "$cert"
if [[ "$mode" == "prepare" ]]; then
    exit 0
fi
export PYTHONPATH="$PWD/src${PYTHONPATH:+:$PYTHONPATH}"
exec "$python" -m uvicorn goods_api.main:create_app --factory \
    --host "$host" --port "$port" --ssl-certfile "$cert" --ssl-keyfile "$key"
