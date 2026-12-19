import argparse
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
from tempfile import TemporaryDirectory

from goods_api.services.updates import AndroidRelease, latest_release


def tool_output(executable: Path, *args: str | Path) -> str:
    result = subprocess.run([str(executable), *map(str, args)], capture_output=True, text=True)
    if result.returncode:
        raise SystemExit(result.stderr.strip() or result.stdout.strip() or f"{executable.name} failed")
    return result.stdout


def publish(apk: Path, build_tools: Path, directory: Path) -> AndroidRelease:
    directory.mkdir(parents=True, exist_ok=True)
    with (directory / ".publish.lock").open("a") as lock, TemporaryDirectory(dir=directory) as staging:
        fcntl.flock(lock, fcntl.LOCK_EX)
        staging = Path(staging)
        staged_apk = staging / "update.apk"
        shutil.copyfile(apk, staged_apk)
        badging = tool_output(build_tools / "aapt", "dump", "badging", staged_apk)
        package = re.search(
            r"^package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']+)'", badging, re.M
        )
        if not package or package[1] != "community.goods.app":
            raise SystemExit("APK 包名必须为 community.goods.app。")
        signing = tool_output(build_tools / "apksigner", "verify", "--print-certs", staged_apk)
        signers = sorted(re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]{64})$", signing, re.M))
        if not signers:
            raise SystemExit("无法读取 APK 签名。")
        with staged_apk.open("rb") as binary:
            digest = hashlib.file_digest(binary, "sha256").hexdigest()
        release = AndroidRelease(
            version_code=int(package[2]), version_name=package[3],
            sha256=digest, size=staged_apk.stat().st_size,
        )
        previous = latest_release(directory)
        if previous is not None:
            previous_data = json.loads((directory / "latest.json").read_text())
            if release == previous and (directory / release.filename).is_file():
                return release
            if signers != previous_data["signers"]:
                raise SystemExit("APK 必须与上一个版本使用相同的签名。")
            if release.version_code <= previous.version_code:
                raise SystemExit(f"新 APK 的 versionCode 必须大于 {previous.version_code}。")
        staged_manifest = staging / "latest.json"
        staged_manifest.write_text(json.dumps({**release.model_dump(), "signers": signers}))
        staged_apk.replace(directory / release.filename)
        staged_manifest.replace(directory / "latest.json")
        return release


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="发布谷子掌柜 APK")
    parser.add_argument("apk", type=Path)
    parser.add_argument("--build-tools", required=True, type=Path)
    args = parser.parse_args()
    release = publish(args.apk, args.build_tools.absolute(), Path(os.getenv("GOODS_UPDATES_DIR", "data/updates")))
    print(f"已发布 {release.version_name}（versionCode {release.version_code}）")
