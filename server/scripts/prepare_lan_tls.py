import fcntl
from pathlib import Path
import secrets
import subprocess
import sys
from tempfile import TemporaryDirectory

def openssl(*args: str, quiet: bool = False) -> bool:
    result = subprocess.run(
        ["openssl", *map(str, args)],
        capture_output=True,
        text=True,
    )
    if result.returncode and not quiet:
        raise SystemExit(result.stderr.strip() or "证书生成失败")
    return result.returncode == 0


def prepare(host: str, root: Path) -> None:
    root.mkdir(parents=True, exist_ok=True)
    ca_cert, ca_key = root / "lan_ca.pem", root / "lan_ca_key.pem"
    leaf = root / "signed" / host
    leaf.mkdir(parents=True, exist_ok=True)
    cert, key = leaf / "lan_cert.pem", leaf / "lan_key.pem"
    with (root / ".certificates.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        with TemporaryDirectory(dir=root) as stage_path:
            stage = Path(stage_path)
            new_key, new_cert = stage / "key.pem", stage / "cert.pem"
            if not ca_cert.exists() and not ca_key.exists():
                openssl(
                    "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-sha256", "-days", "1825",
                    "-subj", "/CN=Goods Community LAN CA",
                    "-addext", "basicConstraints=critical,CA:TRUE,pathlen:0",
                    "-addext", "keyUsage=critical,keyCertSign,cRLSign",
                    "-keyout", new_key, "-out", new_cert,
                )
                new_key.replace(ca_key)
                new_cert.replace(ca_cert)
            if not ca_cert.is_file() or not ca_key.is_file():
                raise SystemExit("局域网 CA 文件不完整，请从备份恢复 data/tls 下的 CA 文件。")
            if key.is_file() and cert.is_file() and openssl(
                "verify", "-CAfile", ca_cert, "-verify_ip", host, "-purpose", "sslserver", cert, quiet=True
            ) and openssl("x509", "-in", cert, "-checkend", "86400", "-noout", quiet=True):
                return

            request, extensions = stage / "server.csr", stage / "extensions.cnf"
            extensions.write_text(
                "[server]\nbasicConstraints=critical,CA:FALSE\n"
                "keyUsage=critical,digitalSignature,keyEncipherment\nextendedKeyUsage=serverAuth\n"
                f"subjectAltName=IP:{host}\n"
            )
            openssl(
                "req", "-new", "-newkey", "rsa:2048", "-nodes",
                "-subj", f"/CN={host}", "-keyout", new_key, "-out", request,
            )
            openssl(
                "x509", "-req", "-in", request, "-CA", ca_cert, "-CAkey", ca_key,
                "-set_serial", f"0x{secrets.token_hex(16)}", "-sha256", "-days", "120",
                "-extfile", extensions, "-extensions", "server", "-out", new_cert,
            )
            openssl("verify", "-CAfile", ca_cert, "-verify_ip", host, "-purpose", "sslserver", new_cert)
            new_key.replace(key)
            new_cert.replace(cert)


if __name__ == "__main__":
    prepare(sys.argv[1], Path("data/tls"))
