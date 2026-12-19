import hashlib
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from fastapi.testclient import TestClient

from goods_api.main import create_app
from goods_api.services.updates import AndroidRelease


class UpdateRoutesTest(unittest.TestCase):
    def test_latest_empty_then_published_with_matching_download(self):
        with TemporaryDirectory() as raw:
            directory = Path(raw)
            apk = b"versioned APK fixture"
            release = AndroidRelease(
                version_code=7, version_name="0.1.7",
                sha256=hashlib.sha256(apk).hexdigest(), size=len(apk),
            )
            with TestClient(create_app(directory / "test.sqlite3", directory)) as client:
                empty = client.get("/api/v1/updates/android")
                self.assertEqual(empty.status_code, 204)
                self.assertEqual(empty.headers["cache-control"], "no-store")

                (directory / "latest.json").write_text(release.model_dump_json())
                self.assertEqual(client.get("/api/v1/updates/android").status_code, 503)
                (directory / release.filename).write_bytes(apk)

                metadata = client.get("/api/v1/updates/android")
                self.assertEqual(metadata.json(), release.model_dump())
                retrieved = client.get(f"/api/v1/updates/android/7/{release.sha256}.apk")
                self.assertEqual(retrieved.content, apk)
                self.assertEqual(retrieved.headers["content-type"], "application/vnd.android.package-archive")
                self.assertEqual(client.get(f"/api/v1/updates/android/8/{release.sha256}.apk").status_code, 404)
