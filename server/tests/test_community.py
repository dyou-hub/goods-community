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
                avatar = client.put(root + "/settings/avatar", headers=seller, json={"photo": PHOTO})
                self.assertEqual(avatar.status_code, 200, avatar.text)
                old_avatar_id = avatar.json()["id"]
                self.assertEqual(client.get(root + f"/images/{old_avatar_id}", headers=buyer).content, PHOTO_BYTES)
                self.assertEqual(client.put(root + "/settings/avatar", headers=seller,
                                            json={"photo": "not-a-jpeg"}).status_code, 422)
                avatar_id = client.put(root + "/settings/avatar", headers=seller, json={"photo": PHOTO}).json()["id"]
                self.assertNotEqual(avatar_id, old_avatar_id)
                self.assertEqual(client.get(root + f"/images/{old_avatar_id}", headers=buyer).status_code, 404)
                self.assertEqual(client.get(root + "/settings", headers=seller).json()["avatar_image"], avatar_id)

                upload = client.post(root + "/goods", headers=seller, json={"photo": PHOTO, "note": "我的第一件收藏"})
                self.assertEqual(upload.status_code, 201, upload.text)
                item = upload.json()["id"]
                cabinet = client.put(root + "/cabinet", headers=seller, json={
                    "name": "蓝色展柜", "tags": ["徽章"], "cover_id": item, "pinned_id": item, "order": [item],
                })
                self.assertEqual(cabinet.status_code, 200, cabinet.text)
                feed = client.get(root + "/home?tag=徽章", headers=buyer).json()
                self.assertEqual(feed["cabinets"][0]["owner_id"], owner)
                self.assertEqual(feed["cabinets"][0]["avatar_image"], avatar_id)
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
                self.assertEqual(client.get(root + f"/images/{avatar_id}", headers=buyer).status_code, 404)
                self.assertEqual(client.post(root + f"/threads/{visitor}", headers=seller,
                                             json={"body": "新消息"}).status_code, 404)
                self.assertEqual(client.get(root + "/settings", headers=buyer).json()["blocked"][0]["peer_id"], owner)
                self.assertEqual(client.put(root + f"/blocks/{owner}", headers=buyer,
                                            json={"blocked": False}).status_code, 204)
                self.assertEqual(client.get(root + f"/images/{image}", headers=buyer).status_code, 200)

            with TestClient(create_app(database)) as client:
                self.assertEqual(client.get(root + f"/goods/{item}", headers=buyer).status_code, 200)

    def test_listing_gallery_order_limits_and_archive_visibility(self):
        with TemporaryDirectory() as directory, TestClient(create_app(Path(directory) / "db")) as client:
            def register(username):
                result = client.post("/api/v1/auth/register", json={"username": username, "password": "test"})
                self.assertEqual(result.status_code, 201)
                return {"Authorization": f"Bearer {result.json()['token']}"}

            seller, buyer, stranger = [register(name) for name in ("seller", "buyer", "stranger")]
            community = "/api/v1/community"
            listings = f"{community}/listings"
            images = [b"\xff\xd8\xff" + bytes([index]) + b"\xff\xd9" for index in range(5)]
            photos = [base64.b64encode(image).decode() for image in images]
            details = {"title": "展示用立牌", "note": "五张图片"}
            for invalid in ({"photos": []}, {"photos": photos + photos[:1]}, {"photos": photos, "photo": PHOTO},
                            {"photos": photos[:4] + ["invalid"]}, {}):
                response = client.post(listings, headers=seller, json={**details, **invalid})
                self.assertEqual(response.status_code, 422, response.text)
            self.assertEqual(client.get(listings, headers=seller).json(), [])

            response = client.post(listings, headers=seller, json={**details, "photos": photos})
            self.assertEqual(response.status_code, 201, response.text)
            endpoint = f"{listings}/{response.json()['id']}"
            gallery = client.get(endpoint, headers=buyer).json()
            self.assertEqual(len(gallery["image_ids"]), 5)
            self.assertEqual(gallery["image_id"], gallery["image_ids"][0])
            image_urls = [f"{community}/images/{image_id}" for image_id in gallery["image_ids"]]
            self.assertEqual([client.get(url, headers=buyer).content for url in image_urls], images)

            self.assertEqual(client.put(f"{endpoint}/favorite", headers=buyer, json={"saved": True}).status_code, 204)
            self.assertEqual(client.post(f"{endpoint}/archive", headers=seller).status_code, 204)
            for url in image_urls:
                self.assertEqual(client.get(url, headers=buyer).status_code, 200)
                self.assertEqual(client.get(url, headers=stranger).status_code, 404)

    def test_cabinet_gallery_and_public_comments(self):
        with TemporaryDirectory() as directory, TestClient(create_app(Path(directory) / "db")) as client:
            def register(username):
                result = client.post("/api/v1/auth/register", json={"username": username, "password": "test"})
                self.assertEqual(result.status_code, 201)
                account = result.json()
                return account["user"]["id"], {"Authorization": f"Bearer {account['token']}"}

            owner, collector = register("collector")
            visitor_id, visitor = register("visitor")
            root = "/api/v1/community"
            cabinet = f"{root}/cabinets/{owner}"
            goods = f"{root}/goods"
            contents = [b"\xff\xd8\xff" + bytes([index]) + b"\xff\xd9" for index in range(5)]
            photos = [base64.b64encode(image).decode() for image in contents]
            self.assertEqual(client.post(goods, headers=collector, json={"photos": photos * 2, "note": "收藏"})
                             .status_code, 422)
            created = client.post(goods, headers=collector, json={"photos": photos, "note": "收藏"})
            self.assertEqual(created.status_code, 201, created.text)
            detail_url = f"{goods}/{created.json()['id']}"
            info = client.get(detail_url, headers=visitor).json()
            ids = info["image_ids"]
            self.assertEqual(len(ids), 5)
            self.assertEqual(ids[0], info["image_id"])
            self.assertEqual([client.get(f"{root}/images/{image}", headers=visitor).content for image in ids],
                             contents)
            self.assertEqual(client.get(cabinet, headers=visitor).json()["items"][0]["image_id"], ids[0])
            self.assertEqual(client.put(detail_url, headers=collector, json={"note": "更新评语"}).status_code, 204)
            self.assertEqual(client.get(detail_url, headers=visitor).json()["image_ids"], ids)
            self.assertEqual(client.put(detail_url, headers=collector, json={"note": "换图", "photos": photos[:2]})
                             .status_code, 204)
            self.assertEqual(len(client.get(detail_url, headers=visitor).json()["image_ids"]), 2)
            self.assertEqual(client.get(f"{root}/images/{ids[-1]}", headers=visitor).status_code, 404)

            comment_url = f"{cabinet}/comments"
            self.assertEqual(client.post(comment_url, json={"body": "好看"}).status_code, 401)
            self.assertEqual(client.post(comment_url, headers=visitor, json={"body": " "}).status_code, 422)
            self.assertEqual(client.post(comment_url, headers=visitor, json={"body": "好看的掌柜"}).status_code, 204)
            comments = client.get(cabinet, headers=collector).json()["comments"]
            self.assertEqual([(row["author_id"], row["body"]) for row in comments], [(visitor_id, "好看的掌柜")])
            self.assertEqual(client.get(detail_url, headers=visitor).json()["comments"], [])
            self.assertEqual(client.post(f"{root}/reports", headers=collector, json={
                "kind": "cabinet_comment", "target_id": str(comments[0]["id"]), "reason": "测试举报",
            }).status_code, 204)
            self.assertEqual(client.put(f"{root}/blocks/{visitor_id}", headers=collector, json={"blocked": True})
                             .status_code, 204)
            self.assertEqual(client.get(cabinet, headers=collector).json()["comments"], [])
            self.assertEqual(client.post(comment_url, headers=visitor, json={"body": "好看"}).status_code, 404)

    def test_feed_separates_posts_and_deletion_cleans_up_owned_goods(self):
        with TemporaryDirectory() as directory, TestClient(create_app(Path(directory) / "db")) as client:
            def register(username):
                response = client.post("/api/v1/auth/register", json={"username": username, "password": "test"})
                self.assertEqual(response.status_code, 201)
                account = response.json()
                return account["user"]["id"], {"Authorization": f"Bearer {account['token']}"}

            owner, author = register("author")
            _, visitor = register("reader")
            root = "/api/v1/community"
            goods = f"{root}/goods"
            feed = f"{root}/feed"
            first = client.post(goods, headers=author, json={
                "photos": [PHOTO, PHOTO], "title": "蓝色徽章", "note": "第一条", "tags": ["徽章"],
            }).json()["id"]
            second = client.post(goods, headers=author, json={
                "photo": PHOTO, "title": "亚克力立牌", "note": "第二条", "tags": ["立牌"],
            }).json()["id"]
            posts = client.get(feed, headers=visitor).json()["goods"]
            self.assertEqual({(row["id"], row["owner_id"]) for row in posts}, {(first, owner), (second, owner)})
            self.assertEqual([row["id"] for row in client.get(feed, headers=visitor, params={"tag": "徽章"})
                              .json()["goods"]], [first])
            self.assertEqual([row["id"] for row in client.get(feed, headers=visitor, params={"q": "亚克力"})
                              .json()["goods"]], [second])
            cabinet = f"{root}/cabinets/{owner}"
            self.assertEqual(client.put(f"{root}/cabinet", headers=author, json={
                "name": "我的收藏", "cover_id": first, "pinned_id": first, "order": [first, second],
            }).status_code, 200)
            self.assertEqual(client.post(f"{goods}/{first}/comments", headers=visitor, json={"body": "喜欢徽章"})
                             .status_code, 204)
            detail = client.get(f"{goods}/{first}", headers=visitor).json()
            self.assertEqual(detail["comments"][0]["body"], "喜欢徽章")
            self.assertEqual(client.get(f"{goods}/{second}", headers=visitor).json()["comments"], [])

            tied = client.get(feed, headers=visitor, params={"sort": "popular"}).json()["goods"]
            self.assertEqual([row["id"] for row in tied], [second, first])
            like = f"{goods}/{first}/like"
            for liked, count in ((True, 1), (True, 1), (False, 0), (True, 1)):
                self.assertEqual(client.put(like, headers=visitor, json={"liked": liked}).status_code, 204)
                detail = client.get(f"{goods}/{first}", headers=visitor).json()
                self.assertEqual((detail["liked"], detail["like_count"]), (int(liked), count))
            author_detail = client.get(f"{goods}/{first}", headers=author).json()
            self.assertEqual((author_detail["liked"], author_detail["like_count"]), (0, 1))
            counts = {row["id"]: row["like_count"] for row in client.get(feed, headers=visitor).json()["goods"]}
            self.assertEqual(counts, {first: 1, second: 0})
            for sort, expected in (("popular", [first, second]), ("latest", [second, first])):
                response = client.get(feed, headers=visitor, params={"sort": sort}).json()
                self.assertEqual(response["sort"], sort)
                ordered = response["goods"]
                self.assertEqual([row["id"] for row in ordered], expected)

            self.assertEqual(client.put(f"{root}/settings/name", headers=visitor,
                                        json={"display_name": "新名称"}).status_code, 204)
            self.assertEqual(client.get(f"{root}/settings", headers=visitor).json()["display_name"], "新名称")
            password = f"{root}/settings/password"
            self.assertEqual(client.put(password, headers=visitor,
                                        json={"current_password": "wrong", "new_password": "changed"}).status_code, 400)
            self.assertEqual(client.put(password, headers=visitor,
                                        json={"current_password": "test", "new_password": "changed"}).status_code, 204)
            for secret, expected in (("test", 401), ("changed", 200)):
                login = client.post("/api/v1/auth/login", json={"username": "reader", "password": secret})
                self.assertEqual(login.status_code, expected)


            self.assertEqual(client.delete(f"{goods}/{first}", headers=visitor).status_code, 404)
            self.assertEqual(client.delete(f"{goods}/{first}", headers=author).status_code, 204)
            self.assertEqual(client.get(f"{goods}/{first}", headers=visitor).status_code, 404)
            for image in detail["image_ids"]:
                self.assertEqual(client.get(f"{root}/images/{image}", headers=visitor).status_code, 404)
            remaining = client.get(cabinet, headers=author).json()
            cover_endpoint = f"{root}/cabinet/cover"
            self.assertEqual(client.put(cover_endpoint, headers=author, json={"photo": PHOTO}).status_code, 204)
            custom = client.get(cabinet, headers=visitor).json()["cover_image"]
            self.assertNotEqual(custom, remaining["cover_image"])
            self.assertEqual(client.get(f"{root}/images/{custom}", headers=visitor).content, PHOTO_BYTES)
            self.assertEqual(client.put(cover_endpoint, headers=author, json={"photo": PHOTO}).status_code, 204)
            self.assertEqual(client.get(f"{root}/images/{custom}", headers=visitor).status_code, 404)
            self.assertIsNone(remaining["pinned_id"])
            self.assertEqual([row["id"] for row in remaining["items"]], [second])
            self.assertEqual(remaining["cover_image"], remaining["items"][0]["image_id"])
            self.assertEqual([row["id"] for row in client.get(feed, headers=visitor).json()["goods"]], [second])

    def test_inbox_unread_watermarks_and_friendship_permissions(self):
        with TemporaryDirectory() as directory, TestClient(create_app(Path(directory) / "db")) as client:
            def register(name):
                response = client.post("/api/v1/auth/register", json={"username": name, "password": "test"})
                self.assertEqual(response.status_code, 201)
                body = response.json()
                return body["user"]["id"], {"Authorization": f"Bearer {body['token']}"}

            alice_id, alice = register("alice")
            bob_id, bob = register("bob")
            _, carol = register("carol")
            root = "/api/v1/community"

            def inbox(headers):
                response = client.get(f"{root}/inbox", headers=headers)
                self.assertEqual(response.status_code, 200, response.text)
                return response.json()

            self.assertEqual(inbox(alice), {"threads": [], "goods": [], "requests": [], "friends": []})
            people = f"{root}/people"
            self.assertEqual(client.get(people).status_code, 401)
            visible_people = client.get(people, headers=alice).json()
            self.assertEqual({row["username"] for row in visible_people}, {"bob", "carol"})
            self.assertTrue(all(row["friendship"] is None for row in visible_people))
            self.assertEqual(client.put(f"{root}/settings/name", headers=bob, json={"display_name": "星光"})
                             .status_code, 204)
            for query in ("BOB", "星光"):
                found = client.get(people, headers=alice, params={"q": query}).json()
                self.assertEqual([row["peer_id"] for row in found], [bob_id])

            chat = f"{root}/threads/{alice_id}"
            for text in ("第一条", "第二条"):
                self.assertEqual(client.post(chat, headers=bob, json={"body": text}).status_code, 204)
            self.assertEqual(inbox(alice)["threads"][0]["unread"], 2)
            self.assertEqual(inbox(bob)["threads"][0]["unread"], 0)
            received = client.get(f"{root}/threads/{bob_id}", headers=alice).json()["items"]
            read_chat = f"{root}/threads/{bob_id}/read"
            self.assertEqual(client.put(read_chat, headers=alice, json={"through": received[0]["id"]})
                             .status_code, 204)
            self.assertEqual(inbox(alice)["threads"][0]["unread"], 1)
            self.assertEqual(client.put(read_chat, headers=alice, json={"through": received[-1]["id"]})
                             .status_code, 204)
            self.assertEqual(inbox(alice)["threads"][0]["unread"], 0)

            posted = client.post(f"{root}/goods", headers=alice, json={"photo": PHOTO, "note": "我的徽章"})
            self.assertEqual(posted.status_code, 201, posted.text)
            goods_id = posted.json()["id"]
            goods = f"{root}/goods/{goods_id}"
            for headers in (bob, alice, bob):
                self.assertEqual(client.post(f"{goods}/comments", headers=headers, json={"body": "喜欢"})
                                 .status_code, 204)
            activity = inbox(alice)["goods"][0]
            self.assertEqual((activity["goods_id"], activity["unread"]), (goods_id, 2))
            latest = client.get(goods, headers=alice).json()["comments"][-1]["id"]
            self.assertEqual(client.put(f"{goods}/comments/read", headers=bob, json={"through": latest})
                             .status_code, 404)
            self.assertEqual(client.put(f"{goods}/comments/read", headers=alice, json={"through": latest})
                             .status_code, 204)
            self.assertEqual(inbox(alice)["goods"][0]["unread"], 0)

            request = f"{root}/friends/{alice_id}/request"
            for _ in range(2):
                self.assertEqual(client.put(request, headers=bob).status_code, 204)
            self.assertEqual([row["peer_id"] for row in inbox(alice)["requests"]], [bob_id])
            self.assertEqual(inbox(bob)["requests"], [])
            incoming = client.get(people, headers=alice, params={"q": "bob"}).json()
            self.assertEqual(incoming[0]["friendship"], "incoming")

            response_path = f"{root}/friends/{bob_id}/response"
            self.assertEqual(client.put(response_path, headers=carol, json={"accepted": True}).status_code, 404)
            self.assertEqual(client.put(response_path, headers=alice, json={"accepted": False}).status_code, 204)
            self.assertEqual(inbox(alice)["requests"], [])
            self.assertEqual(inbox(bob)["friends"], [])
            self.assertEqual(client.put(request, headers=bob).status_code, 204)
            self.assertEqual(client.put(response_path, headers=alice, json={"accepted": True}).status_code, 204)
            self.assertEqual([row["peer_id"] for row in inbox(alice)["friends"]], [bob_id])
            self.assertEqual([row["peer_id"] for row in inbox(bob)["friends"]], [alice_id])
            self.assertEqual(client.get(f"{root}/cabinets/{bob_id}", headers=alice).json()["friendship"], "accepted")
            self.assertEqual(client.put(f"{root}/blocks/{bob_id}", headers=alice, json={"blocked": True})
                             .status_code, 204)
            self.assertEqual(inbox(alice)["friends"], [])
            self.assertEqual(inbox(alice)["goods"], [])
            self.assertEqual(inbox(alice)["threads"], [])
            self.assertEqual(client.get(people, headers=alice, params={"q": "bob"}).json(), [])

            self.assertEqual(client.put(request, headers=bob).status_code, 404)
