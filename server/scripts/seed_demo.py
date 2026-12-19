"""Insert local demo accounts, public collections, and sale listings."""
import argparse
import fcntl
import json
import os
from pathlib import Path
import secrets
import time
from uuid import NAMESPACE_URL, uuid5

from argon2 import PasswordHasher

from goods_api.db.database import Database


ASSETS = Path(__file__).resolve().parent.parent / "demo_assets"


def demo_id(key: str) -> str:
    return uuid5(NAMESPACE_URL, f"goods-community/demo-v1/{key}").hex


def credentials(path: Path, fixtures: list[dict]) -> dict:
    if not path.exists():
        values = {fixture["username"]: secrets.token_urlsafe(12) for fixture in fixtures}
        descriptor = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        with os.fdopen(descriptor, "w") as output:
            json.dump(values, output, ensure_ascii=False, indent=2)
            output.write("\n")
    return json.loads(path.read_text())


def seed(database: Database, credential_path: Path, gallery: bool = False) -> tuple[int, int, int]:
    source = ASSETS / ("gallery/fixtures.json" if gallery else "fixtures.json")
    fixtures = json.loads(source.read_text())
    photo_names = {item["photo"] for fixture in fixtures for item in fixture["items"]}
    photos = {name: (source.parent / "photos" / f"{name}.jpg").read_bytes() for name in photo_names}
    avatars = {fixture["key"]: (source.parent / "avatars" / f'{fixture["key"]}.jpg').read_bytes()
               for fixture in fixtures if gallery}
    database.initialize()
    hasher = PasswordHasher()

    with (database.path.parent / ".demo-seed.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        passwords = credentials(credential_path, fixtures)
        with database.connect() as connection:
            connection.execute("BEGIN IMMEDIATE")
            for fixture in fixtures:
                username = fixture["username"]
                owner = demo_id(fixture["key"])
                existing = connection.execute(
                    "SELECT id FROM accounts WHERE username_key=?", (username.casefold(),),
                ).fetchone()
                if existing and existing["id"] != owner:
                    raise SystemExit(f"已有同名账号，未修改数据库：{username}")
                if not existing:
                    connection.execute(
                        "INSERT INTO accounts(id,username,username_key,password_hash) VALUES (?,?,?,?)",
                        (owner, username, username.casefold(), hasher.hash(passwords[username])),
                    )

                connection.execute("INSERT OR IGNORE INTO cabinets VALUES (?,?)", (owner, fixture["cabinet"]))
                if gallery and not connection.execute(
                    "SELECT image_id FROM profile_avatars WHERE owner_id=?", (owner,),
                ).fetchone():
                    avatar_id = demo_id(fixture["key"] + "/avatar")
                    connection.execute("INSERT INTO community_images VALUES (?,?,?)",
                                       (avatar_id, owner, avatars[fixture["key"]]))
                    connection.execute("INSERT INTO profile_avatars VALUES (?,?)", (owner, avatar_id))
                school = fixture["school"]
                connection.execute("INSERT OR IGNORE INTO campus_profiles VALUES (?,?,?)",
                                   (owner, school, school.casefold()))
                connection.executemany("INSERT OR IGNORE INTO cabinet_tags VALUES (?,?,?)",
                                       [(owner, label, label.casefold()) for label in fixture["tags"]])
                for position, item in enumerate(fixture["items"]):
                    key = item["photo"]
                    photo = photos[key]
                    goods_id, goods_photo = demo_id(key + "/goods"), demo_id(key + "/goods-photo")
                    if not connection.execute("SELECT id FROM goods WHERE id=?", (goods_id,)).fetchone():
                        connection.execute("INSERT INTO community_images VALUES (?,?,?)",
                                           (goods_photo, owner, photo))
                        connection.execute("INSERT INTO goods VALUES (?,?,?,?,?,?,?,?,?)", (
                            goods_id, owner, goods_photo, item["title"], item["note"], item["work"],
                            item["character"], item["category"], position,
                        ))
                        connection.executemany("INSERT INTO goods_tags VALUES (?,?,?)",
                                               [(goods_id, tag, tag.casefold()) for tag in item["tags"]])
                    sale = item.get("sale")
                    listing_id, listing_photo = demo_id(key + "/sale"), demo_id(key + "/sale-photo")
                    if sale and not connection.execute("SELECT id FROM listings WHERE id=?", (listing_id,)).fetchone():
                        connection.execute("INSERT INTO community_images VALUES (?,?,?)", (listing_photo, owner, photo))
                        connection.execute("""
                            INSERT INTO listings(id,seller_id,image_id,title,note,price_cents,created_at)
                            VALUES (?,?,?,?,?,?,?)
                        """, (listing_id, owner, listing_photo, item["title"],
                              sale["note"], sale["price_cents"], int(time.time()) - position))

                cover = demo_id(fixture["items"][0]["photo"] + "/goods")
                connection.execute("INSERT OR IGNORE INTO cabinet_details VALUES (?,?,?,?,?)",
                                   (owner, fixture["caption"], fixture["theme"], cover, cover))

    goods = [item for fixture in fixtures for item in fixture["items"]]
    return len(fixtures), len(goods), sum("sale" in item for item in goods)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--database", type=Path,
                        default=Path(os.getenv("GOODS_DATABASE", "data/goods.sqlite3")))
    parser.add_argument("--gallery", action="store_true", help="加载 50 个公开掌柜")
    options = parser.parse_args()
    path = options.database
    suffix = "gallery-demo-accounts" if options.gallery else "demo-accounts"
    credential_path = path.with_name(f"{path.stem}-{suffix}.json")
    accounts, goods, listings = seed(Database(path), credential_path, gallery=options.gallery)
    print(f"演示数据已就绪：{accounts} 个账号、{goods} 件收藏、{listings} 件出售商品")
    print(f"演示登录账号及密码：{credential_path.resolve()}")
