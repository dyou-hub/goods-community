from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from fastapi.testclient import TestClient

from goods_api.main import create_app


class AuthTest(unittest.TestCase):
    def test_independent_accounts_session_revocation_and_server_restart(self):
        with TemporaryDirectory() as data:
            path = Path(data) / "goods.sqlite3"
            with TestClient(create_app(path)) as client:
                first = client.post("/api/v1/auth/register", json={"username": " Lin_student ", "password": "first"}).json()
                second = client.post("/api/v1/auth/register", json={"username": "moon_test", "password": "second"}).json()
                headers = lambda token: {"Authorization": f"Bearer {token}"}
                for account in (first, second):
                    reply = client.get("/api/v1/auth/me", headers=headers(account["token"]))
                    self.assertEqual(reply.json(), account["user"])
                self.assertNotEqual(first["user"]["id"], second["user"]["id"])
                self.assertEqual(client.post("/api/v1/auth/logout", headers=headers(first["token"])).status_code, 204)
                self.assertEqual(client.get("/api/v1/auth/me", headers=headers(first["token"])).status_code, 401)
            with TestClient(create_app(path)) as client:
                self.assertEqual(client.get("/api/v1/auth/me", headers=headers(second["token"])).status_code, 200)
                rejected = client.post("/api/v1/auth/login", json={"username": "Lin_student", "password": "wrong"})
                self.assertEqual(rejected.status_code, 401)
                logged_in = client.post("/api/v1/auth/login", json={"username": "Lin_student", "password": "first"})
                self.assertEqual(logged_in.json()["user"], first["user"])

    def test_concurrent_equivalent_usernames(self):
        with TemporaryDirectory() as data, TestClient(create_app(Path(data) / "goods.sqlite3")) as client:
            with ThreadPoolExecutor(max_workers=2) as workers:
                replies = list(workers.map(
                    lambda username: client.post("/api/v1/auth/register", json={"username": username, "password": "test"}),
                    (" UserOne ", "userone"),
                ))
            self.assertEqual(sorted(response.status_code for response in replies), [201, 409])
            conflict = next(response for response in replies if response.status_code == 409)
            self.assertEqual(conflict.json(), {"detail": "USERNAME_TAKEN"})


if __name__ == "__main__":
    unittest.main()
