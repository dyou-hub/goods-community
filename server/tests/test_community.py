import base64
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from fastapi.testclient import TestClient

from goods_api.main import create_app


PHOTO_BYTES = b"\xff\xd8\xffdemo-image\xff\xd9"
PHOTO = base64.b64encode(PHOTO_BYTES).decode()


class CommunityTest(unittest.TestCase):
    def test_two_accounts_share_cabinets_trade_and_messages(self):
        with TemporaryDirectory() as directory:
            database = Path(directory) / "demo.sqlite3"
            with TestClient(create_app(database)) as client:
                def register(username):
                    response = client.post("/api/v1/auth/register", json={"username": username, "password": "test"})
                    self.assertEqual(response.status_code, 201)
                    body = response.json()
                    return body["user"]["id"], {"Authorization": f"Bearer {body['token']}"}

                owner, seller = register("cabinet_owner")
                visitor, buyer = register("visitor")
                root = "/api/v1/community"
                self.assertEqual(client.get(root + "/home").status_code, 401)
                self.assertEqual(client.get(root + "/home", headers=buyer).json()["cabinets"], [])

                upload = client.post(root + "/goods", headers=seller, json={"photo": PHOTO, "note": "我的第一件收藏"})
                self.assertEqual(upload.status_code, 201, upload.text)
                item = upload.json()["id"]
                cabinet = client.put(root + "/cabinet", headers=seller, json={
                    "name": "蓝色展柜", "tags": ["徽章"], "cover_id": item, "pinned_id": item, "order": [item],
                })
                self.assertEqual(cabinet.status_code, 200, cabinet.text)
                feed = client.get(root + "/home?tag=徽章", headers=buyer).json()
                self.assertEqual(feed["cabinets"][0]["owner_id"], owner)
                image = feed["cabinets"][0]["cover_image"]
                self.assertEqual(client.get(root + f"/images/{image}", headers=buyer).content, PHOTO_BYTES)
                self.assertEqual(client.post(root + f"/goods/{item}/comments", headers=buyer,
                                             json={"body": "喜欢"}).status_code, 204)
                self.assertEqual(client.get(root + f"/goods/{item}", headers=seller).json()["comments"][0]["body"], "喜欢")
                changed = {"title": "展柜徽章", "note": "更新评语", "tags": ["徽章", "徽章"]}
                self.assertEqual(client.put(root + f"/goods/{item}", headers=buyer, json=changed).status_code, 404)
                self.assertEqual(client.put(root + f"/goods/{item}", headers=seller, json=changed).status_code, 204)
                detail = client.get(root + f"/goods/{item}", headers=buyer).json()
                self.assertEqual((detail["image_id"], detail["note"], detail["tags"]), (image, "更新评语", ["徽章"]))

                sale = client.post(root + "/listings", headers=seller, json={
                    "photo": PHOTO, "title": "立牌", "note": "全新", "price_cents": 3500,
                })
                self.assertEqual(sale.status_code, 201, sale.text)
                listing = sale.json()["id"]
                self.assertEqual(client.get(root + "/listings?campus=true", headers=buyer).json(), [])
                for header in (seller, buyer):
                    self.assertEqual(client.put(root + "/settings/school", headers=header,
                                                json={"school": "同一学校"}).status_code, 204)
                self.assertEqual(client.get(root + "/listings?campus=true", headers=buyer).json()[0]["id"], listing)
                self.assertEqual(client.post(root + f"/listings/{listing}/archive", headers=buyer).status_code, 404)
                self.assertEqual(client.put(root + f"/listings/{listing}/favorite", headers=buyer,
                                            json={"saved": True}).status_code, 204)
                self.assertEqual(client.post(root + f"/threads/{owner}", headers=buyer,
                                             json={"body": "立牌还在吗？"}).status_code, 204)
                thread = client.get(root + "/threads", headers=seller).json()
                self.assertEqual(thread[0]["peer_id"], visitor)
                self.assertEqual(client.get(root + f"/threads/{visitor}", headers=seller).json()["items"][0]["body"], "立牌还在吗？")
                self.assertEqual(client.post(root + f"/listings/{listing}/archive", headers=seller).status_code, 204)
                self.assertEqual(client.get(root + "/listings", headers=buyer).json(), [])
                saved = client.get(root + "/listings?scope=saved", headers=buyer).json()
                self.assertEqual(saved[0]["archived"], 1)
                self.assertEqual(client.get(root + f"/listings/{listing}", headers=buyer).status_code, 200)

                self.assertEqual(client.post(root + "/reports", headers=buyer, json={
                    "kind": "goods", "target_id": item, "reason": "反馈",
                }).status_code, 204)
                self.assertEqual(client.put(root + f"/blocks/{owner}", headers=buyer,
                                            json={"blocked": True}).status_code, 204)
                self.assertEqual(client.get(root + f"/images/{image}", headers=buyer).status_code, 404)
                self.assertEqual(client.post(root + f"/threads/{visitor}", headers=seller,
                                             json={"body": "新消息"}).status_code, 404)
                self.assertEqual(client.get(root + "/settings", headers=buyer).json()["blocked"][0]["peer_id"], owner)
                self.assertEqual(client.put(root + f"/blocks/{owner}", headers=buyer,
                                            json={"blocked": False}).status_code, 204)
                self.assertEqual(client.get(root + f"/images/{image}", headers=buyer).status_code, 200)

            with TestClient(create_app(database)) as client:
                self.assertEqual(client.get(root + f"/goods/{item}", headers=buyer).status_code, 200)
