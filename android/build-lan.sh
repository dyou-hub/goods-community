#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

server_launcher="../server/run-lan.sh"
host="${1:-}"
port="${2:-${GOODS_PORT:-8443}}"
if [[ -z "$host" ]]; then
    host="$("$server_launcher" --address)"
fi
if [[ ! "$host" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ || ! "$port" =~ ^[0-9]+$ ]]; then
    echo "请提供局域网 IPv4 和数字端口。"
    exit 1
fi
ca="${GOODS_LAN_CA:-../server/data/tls/lan_ca.pem}"
if [[ -z "${GOODS_LAN_CA:-}" ]]; then
    GOODS_PORT="$port" "$server_launcher" "$host" --prepare >/dev/null
    openssl verify -CAfile "$ca" -verify_ip "$host" "../server/data/tls/signed/$host/lan_cert.pem"
fi
openssl x509 -in "$ca" -noout

if [[ -x ./gradlew ]]; then
    builder="./gradlew"
else
    builder="${GOODS_GRADLE:-gradle}"
fi

mkdir -p app/src/main/res/{raw,xml} dist
cp "$ca" app/src/main/res/raw/lan_cert.pem
cat > app/src/main/res/xml/network_security_config.xml <<'CONFIG'
<network-security-config>
    <base-config cleartextTrafficPermitted="false">
        <trust-anchors>
            <certificates src="@raw/lan_cert" />
        </trust-anchors>
    </base-config>
</network-security-config>
CONFIG

"$builder" --no-daemon "-PgoodsApiBaseUrl=https://$host:$port/api/v1/" :app:assembleDebug
cp app/build/outputs/apk/debug/app-debug.apk dist/goods-lan.apk
printf 'APK: %s/dist/goods-lan.apk\n' "$PWD"
