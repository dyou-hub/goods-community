import time
from uuid import uuid4

from goods_api.db.database import Database


class Missing(Exception):
    pass



class Invalid(Exception):
    pass


VISIBLE = """NOT EXISTS (
    SELECT 1 FROM user_blocks b
    WHERE (b.user_id = :viewer AND b.peer_id = {owner})
       OR (b.peer_id = :viewer AND b.user_id = {owner})
)"""


def as_rows(connection, sql, **args):
    return [dict(row) for row in connection.execute(sql, args)]


def one(connection, sql, **args):
    row = connection.execute(sql, args).fetchone()
    if row is None:
        raise Missing
    return dict(row)


GALLERY = """
    SELECT c.owner_id, c.name, a.username, COALESCE(d.caption, '') caption,
           COALESCE(d.theme, 'blue') theme, d.pinned_id, av.image_id avatar_image,
           COALESCE(custom.image_id, cover.image_id, (
               SELECT image_id FROM goods fallback WHERE fallback.owner_id=c.owner_id
               ORDER BY fallback.rowid DESC LIMIT 1
           )) cover_image
    FROM cabinets c JOIN accounts a ON a.id=c.owner_id
    LEFT JOIN cabinet_details d ON d.owner_id=c.owner_id
    LEFT JOIN profile_avatars av ON av.owner_id=c.owner_id
    LEFT JOIN cabinet_covers custom ON custom.owner_id=c.owner_id
    LEFT JOIN goods cover ON cover.id=d.cover_id AND cover.owner_id=c.owner_id
"""

LISTINGS = """
    SELECT l.id, l.seller_id, a.username seller, l.title, l.note, l.image_id,
           l.price_cents, l.archived, l.created_at, COALESCE(p.school,'') school, av.image_id avatar_image,
           EXISTS (SELECT 1 FROM listing_favorites f
                   WHERE f.user_id=:viewer AND f.listing_id=l.id) saved
    FROM listings l JOIN accounts a ON a.id=l.seller_id
    LEFT JOIN campus_profiles p ON p.owner_id=l.seller_id
    LEFT JOIN profile_avatars av ON av.owner_id=l.seller_id
"""


class Community:
    def __init__(self, database: Database):
        self.db = database

    def goods_feed(self, viewer, query, tag, sort):
        with self.db.connect() as c:
            return as_rows(c, f"""
                SELECT g.id,g.owner_id,g.title,g.note,g.image_id,a.username,av.image_id avatar_image,
                       (SELECT COUNT(*) FROM goods_likes l WHERE l.goods_id=g.id) like_count
                FROM goods g JOIN accounts a ON a.id=g.owner_id
                LEFT JOIN profile_avatars av ON av.owner_id=g.owner_id
                WHERE {VISIBLE.format(owner="g.owner_id")}
                  AND (:tag='' OR EXISTS (
                      SELECT 1 FROM goods_tags t WHERE t.goods_id=g.id AND t.tag_key=:tag
                  ))
                  AND (:query='' OR instr(lower(g.title),:query)>0 OR instr(lower(g.note),:query)>0
                       OR instr(lower(g.work),:query)>0 OR instr(lower(g.character),:query)>0
                       OR instr(lower(a.username),:query)>0 OR EXISTS (
                           SELECT 1 FROM goods_tags t WHERE t.goods_id=g.id AND instr(t.tag_key,:query)>0
                       ))
                ORDER BY CASE WHEN :sort='popular' THEN like_count END DESC, g.rowid DESC
            """, viewer=viewer, query=query.casefold(), tag=tag.casefold(), sort=sort)

    def goods_tags(self, viewer, query):
        with self.db.connect() as c:
            return as_rows(c, f"""
                SELECT min(t.tag) name, count(*) uses
                FROM goods_tags t JOIN goods g ON g.id=t.goods_id
                WHERE {VISIBLE.format(owner="g.owner_id")} AND instr(t.tag_key,:query)>0
                GROUP BY t.tag_key ORDER BY uses DESC, name LIMIT 50
            """, viewer=viewer, query=query.casefold())

    def gallery(self, viewer, query, tag):
        with self.db.connect() as c:
            return as_rows(c, GALLERY + f"""
                WHERE {VISIBLE.format(owner="c.owner_id")}
                  AND EXISTS (SELECT 1 FROM goods g WHERE g.owner_id=c.owner_id)
                  AND (:tag='' OR EXISTS (SELECT 1 FROM cabinet_tags t
                      WHERE t.owner_id=c.owner_id AND t.tag_key=:tag))
                  AND (:query='' OR instr(lower(c.name), :query)>0 OR EXISTS (
                      SELECT 1 FROM cabinet_tags t WHERE t.owner_id=c.owner_id AND instr(t.tag_key,:query)>0))
                ORDER BY random()
            """, viewer=viewer, query=query.lower(), tag=tag.casefold())

    def tags(self, viewer, query):
        with self.db.connect() as c:
            return as_rows(c, f"""
                SELECT min(t.tag) name, count(*) uses
                FROM cabinet_tags t
                WHERE {VISIBLE.format(owner="t.owner_id")}
                  AND EXISTS (SELECT 1 FROM goods g WHERE g.owner_id=t.owner_id)
                  AND instr(t.tag_key,:query)>0
                GROUP BY tag_key ORDER BY uses DESC, name LIMIT 50
            """, viewer=viewer, query=query.casefold())

    @staticmethod
    def _cabinet(c, viewer, owner):
        return one(c, GALLERY + f"""
            WHERE c.owner_id=:owner AND {VISIBLE.format(owner="c.owner_id")}
        """, owner=owner, viewer=viewer)

    def cabinet(self, viewer, owner):
        with self.db.connect() as c:
            result = self._cabinet(c, viewer, owner)
            result["items"] = as_rows(c, """
                SELECT * FROM goods WHERE owner_id=:owner ORDER BY position,id
            """, owner=owner)
            result["tags"] = [row["tag"] for row in as_rows(
                c, "SELECT tag FROM cabinet_tags WHERE owner_id=:owner ORDER BY rowid", owner=owner
            )]
            result["comments"] = as_rows(c, f"""
                SELECT m.id,m.author_id,a.username,m.body,av.image_id avatar_image FROM cabinet_comments m
                JOIN accounts a ON a.id=m.author_id
                LEFT JOIN profile_avatars av ON av.owner_id=m.author_id
                WHERE m.owner_id=:owner AND {VISIBLE.format(owner="m.author_id")}
                ORDER BY m.id
            """, owner=owner, viewer=viewer)
            return result

    def comment_on_cabinet(self, viewer, owner, body):
        with self.db.connect() as c:
            c.execute("BEGIN IMMEDIATE")
            self._cabinet(c, viewer, owner)
            c.execute("INSERT INTO cabinet_comments(owner_id,author_id,body) VALUES (?,?,?)",
                      (owner, viewer, body))

    def save_cabinet(self, owner, name, caption, theme, tags, cover, pinned, order):
        with self.db.connect() as c:
            c.execute("BEGIN IMMEDIATE")
            owned = {row["id"] for row in as_rows(c, "SELECT id FROM goods WHERE owner_id=:owner", owner=owner)}
            if (cover and cover not in owned) or (pinned and pinned not in owned):
                raise Invalid
            if order is not None and (len(order) != len(owned) or set(order) != owned):
                raise Invalid
            c.execute("UPDATE cabinets SET name=? WHERE owner_id=?", (name, owner))
            c.execute("""
                INSERT INTO cabinet_details VALUES (?, ?, ?, ?, ?)
                ON CONFLICT(owner_id) DO UPDATE SET caption=excluded.caption, theme=excluded.theme,
                    cover_id=excluded.cover_id, pinned_id=excluded.pinned_id
            """, (owner, caption, theme, cover, pinned))
            if cover:
                custom = c.execute("SELECT image_id FROM cabinet_covers WHERE owner_id=?", (owner,)).fetchone()
                if custom:
                    c.execute("DELETE FROM cabinet_covers WHERE owner_id=?", (owner,))
                    c.execute("DELETE FROM community_images WHERE id=?", (custom["image_id"],))
            c.execute("DELETE FROM cabinet_tags WHERE owner_id=?", (owner,))
            c.executemany("INSERT INTO cabinet_tags VALUES (?, ?, ?)",
                          [(owner, label, normalized) for normalized, label in tags.items()])
            if order is not None:
                c.executemany("UPDATE goods SET position=? WHERE id=?", enumerate(order))

    @staticmethod
    def _add_image(c, owner, photo):
        image = uuid4().hex
        c.execute("INSERT INTO community_images VALUES (?, ?, ?)", (image, owner, photo))
        return image

    def add_goods(self, owner, photos, title, note, work, character, category, tags):
        with self.db.connect() as c:
            image = self._add_image(c, owner, photos[0])
            goods = uuid4().hex
            c.execute("""
                INSERT INTO goods VALUES (?, ?, ?, ?, ?, ?, ?, ?,
                    COALESCE((SELECT MAX(position)+1 FROM goods WHERE owner_id=?),0))
            """, (goods, owner, image, title, note, work, character, category, owner))
            self._add_goods_gallery(c, goods, owner, photos[1:])
            self._save_goods_tags(c, goods, tags)
            return goods

    def _add_goods_gallery(self, c, item, owner, extra_photos):
        for position, photo in enumerate(extra_photos, start=1):
            image = self._add_image(c, owner, photo)
            c.execute("INSERT INTO goods_photos(goods_id,position,image_id) VALUES (?,?,?)",
                      (item, position, image))

    @staticmethod
    def _goods_gallery(c, item):
        return [row["image_id"] for row in c.execute(
            "SELECT image_id FROM goods_photos WHERE goods_id=? ORDER BY position", (item,)
        )]

    @staticmethod
    def _save_goods_tags(c, item, tags):
        c.execute("DELETE FROM goods_tags WHERE goods_id=?", (item,))
        c.executemany("INSERT INTO goods_tags VALUES (?, ?, ?)",
                      [(item, label, normalized) for normalized, label in tags.items()])

    def edit_goods(self, owner, item, photos, title, note, work, character, category, tags):
        with self.db.connect() as c:
            c.execute("BEGIN IMMEDIATE")
            previous = one(c, "SELECT image_id FROM goods WHERE id=:item AND owner_id=:owner",
                           item=item, owner=owner)["image_id"]
            image = self._add_image(c, owner, photos[0]) if photos is not None else previous
            c.execute("""
                UPDATE goods SET image_id=?,title=?,note=?,work=?,character=?,category=?
                WHERE id=? AND owner_id=?
            """, (image, title, note, work, character, category, item, owner))
            self._save_goods_tags(c, item, tags)
            if photos is not None:
                old_images = [previous, *self._goods_gallery(c, item)]
                c.execute("DELETE FROM goods_photos WHERE goods_id=?", (item,))
                self._add_goods_gallery(c, item, owner, photos[1:])
                c.executemany("DELETE FROM community_images WHERE id=?", ((image_id,) for image_id in old_images))

    def delete_goods(self, owner, item):
        with self.db.connect() as c:
            c.execute("BEGIN IMMEDIATE")
            row = one(c, "SELECT image_id FROM goods WHERE id=:item AND owner_id=:owner",
                      item=item, owner=owner)
            photos = [row["image_id"], *self._goods_gallery(c, item)]
            c.execute("DELETE FROM goods_comments WHERE goods_id=?", (item,))
            c.execute("DELETE FROM goods_tags WHERE goods_id=?", (item,))
            c.execute("DELETE FROM goods_photos WHERE goods_id=?", (item,))
            c.execute("""
                UPDATE cabinet_details
                SET cover_id = NULLIF(cover_id,:item), pinned_id = NULLIF(pinned_id,:item)
                WHERE owner_id=:owner AND (cover_id=:item OR pinned_id=:item)
            """, {"item": item, "owner": owner})
            c.execute("DELETE FROM goods WHERE id=?", (item,))
            c.executemany("DELETE FROM community_images WHERE id=?", ((image,) for image in photos))

    @staticmethod
    def _goods(c, viewer, item):
        return one(c, f"""
            SELECT g.*, a.username FROM goods g JOIN accounts a ON a.id=g.owner_id
            WHERE g.id=:item AND {VISIBLE.format(owner="g.owner_id")}
        """, viewer=viewer, item=item)

    def goods(self, viewer, item):
        with self.db.connect() as c:
            result = self._goods(c, viewer, item)
            result.update(one(c, """
                SELECT COUNT(*) like_count, COALESCE(MAX(user_id=:viewer),0) liked
                FROM goods_likes WHERE goods_id=:item
            """, item=item, viewer=viewer))
            result["image_ids"] = [result["image_id"], *self._goods_gallery(c, item)]
            result["tags"] = [row["tag"] for row in as_rows(
                c, "SELECT tag FROM goods_tags WHERE goods_id=:item ORDER BY rowid", item=item
            )]
            result["comments"] = as_rows(c, f"""
                SELECT m.id,m.author_id,a.username,m.body,av.image_id avatar_image FROM goods_comments m
                JOIN accounts a ON a.id=m.author_id
                LEFT JOIN profile_avatars av ON av.owner_id=m.author_id
                WHERE m.goods_id=:item AND {VISIBLE.format(owner="m.author_id")}
                ORDER BY m.id
            """, viewer=viewer, item=item)
            return result

    def like_goods(self, viewer, item, liked):
        with self.db.connect() as c:
            c.execute("BEGIN IMMEDIATE")
            self._goods(c, viewer, item)
            if liked:
                c.execute("INSERT OR IGNORE INTO goods_likes VALUES (?,?)", (item, viewer))
            else:
                c.execute("DELETE FROM goods_likes WHERE goods_id=? AND user_id=?", (item, viewer))

    def comment(self, viewer, item, body):
        with self.db.connect() as c:
            c.execute("BEGIN IMMEDIATE")
            self._goods(c, viewer, item)
            c.execute("INSERT INTO goods_comments(goods_id,author_id,body) VALUES (?,?,?)",
                      (item, viewer, body))

    def image(self, viewer, image):
        with self.db.connect() as c:
            return one(c, f"""
                SELECT i.content FROM community_images i
                WHERE i.id=:image AND {VISIBLE.format(owner="i.owner_id")} AND (
                    EXISTS (SELECT 1 FROM profile_avatars av WHERE av.image_id=i.id)
                    OR EXISTS (SELECT 1 FROM cabinet_covers cc WHERE cc.image_id=i.id)
                    OR EXISTS (SELECT 1 FROM goods g WHERE g.image_id=i.id)
                    OR EXISTS (SELECT 1 FROM goods_photos p WHERE p.image_id=i.id)
                    OR EXISTS (SELECT 1 FROM listings l WHERE (
                        l.image_id=i.id OR l.id IN (
                            SELECT listing_id FROM listing_photos WHERE image_id=i.id
                        )
                    ) AND (
                        l.archived=0 OR l.seller_id=:viewer OR EXISTS (
                            SELECT 1 FROM listing_favorites f WHERE f.user_id=:viewer AND f.listing_id=l.id
                        )
                    ))
                )
            """, viewer=viewer, image=image)["content"]

    def add_listing(self, seller, photos, title, note, price):
        with self.db.connect() as c:
            image = self._add_image(c, seller, photos[0])
            listing = uuid4().hex
            c.execute("""
                INSERT INTO listings(id,seller_id,image_id,title,note,price_cents,created_at)
                VALUES (?,?,?,?,?,?,?)
            """, (listing, seller, image, title, note, price, int(time.time())))
            for position, photo in enumerate(photos[1:], start=1):
                image = self._add_image(c, seller, photo)
                c.execute("INSERT INTO listing_photos(listing_id,position,image_id) VALUES (?,?,?)",
                          (listing, position, image))
            return listing

    def listings(self, viewer, scope, query, campus):
        with self.db.connect() as c:
            return as_rows(c, LISTINGS + f"""
                WHERE {VISIBLE.format(owner="l.seller_id")} AND (
                    (:scope='public' AND l.archived=0)
                    OR (:scope='mine' AND l.seller_id=:viewer)
                    OR (:scope='saved' AND EXISTS (
                       SELECT 1 FROM listing_favorites f WHERE f.user_id=:viewer AND f.listing_id=l.id
                    ))
                ) AND instr(lower(l.title),:query)>0
                AND (:campus=0 OR (p.school_key<>'' AND p.school_key=(
                    SELECT school_key FROM campus_profiles WHERE owner_id=:viewer
                )))
                ORDER BY l.created_at DESC,l.rowid DESC
            """, viewer=viewer, scope=scope, query=query.lower(), campus=campus)

    @staticmethod
    def _listing(c, viewer, item):
        return one(c, LISTINGS + f"""
            WHERE l.id=:item AND {VISIBLE.format(owner="l.seller_id")}
              AND (l.archived=0 OR l.seller_id=:viewer OR EXISTS (
                  SELECT 1 FROM listing_favorites f WHERE f.user_id=:viewer AND f.listing_id=l.id
              ))
        """, viewer=viewer, item=item)

    def listing(self, viewer, item):
        with self.db.connect() as c:
            listing = dict(self._listing(c, viewer, item))
            extra = c.execute("SELECT image_id FROM listing_photos WHERE listing_id=? ORDER BY position",
                              (item,))
            listing["image_ids"] = [listing["image_id"], *(row["image_id"] for row in extra)]
            return listing

    def favorite(self, viewer, item, saved):
        with self.db.connect() as c:
            c.execute("BEGIN IMMEDIATE")
            row = self._listing(c, viewer, item)
            if saved and row["archived"]:
                raise Invalid
            if saved:
                c.execute("INSERT OR IGNORE INTO listing_favorites VALUES (?,?)", (viewer, item))
            else:
                c.execute("DELETE FROM listing_favorites WHERE user_id=? AND listing_id=?", (viewer, item))

    def archive(self, viewer, item):
        with self.db.connect() as c:
            if not c.execute("UPDATE listings SET archived=1 WHERE id=? AND seller_id=?",
                             (item, viewer)).rowcount:
                raise Missing

    def threads(self, viewer):
        with self.db.connect() as c:
            return as_rows(c, f"""
                WITH peers AS (
                    SELECT max(id) latest, CASE WHEN sender_id=:viewer THEN recipient_id ELSE sender_id END peer_id
                    FROM private_messages WHERE sender_id=:viewer OR recipient_id=:viewer GROUP BY peer_id
                )
                SELECT a.id peer_id,a.username,m.body,m.created_at,av.image_id avatar_image,
                       (SELECT COUNT(*) FROM private_messages incoming
                        WHERE incoming.sender_id=a.id AND incoming.recipient_id=:viewer
                          AND incoming.id>COALESCE(r.last_id,0)) unread
                FROM peers p JOIN accounts a ON a.id=p.peer_id
                JOIN private_messages m ON m.id=p.latest
                LEFT JOIN chat_reads r ON r.reader_id=:viewer AND r.peer_id=p.peer_id
                LEFT JOIN profile_avatars av ON av.owner_id=a.id WHERE {VISIBLE.format(owner="a.id")}
                ORDER BY m.id DESC
            """, viewer=viewer)

    @staticmethod
    def _peer(c, viewer, peer):
        if viewer == peer:
            raise Invalid
        return one(c, f"""
            SELECT a.username,av.image_id avatar_image FROM accounts a
            LEFT JOIN profile_avatars av ON av.owner_id=a.id WHERE a.id=:peer AND {VISIBLE.format(owner="a.id")}
        """, viewer=viewer, peer=peer)

    def messages(self, viewer, peer):
        with self.db.connect() as c:
            interlocutor = self._peer(c, viewer, peer)
            rows = as_rows(c, """
                SELECT * FROM (
                    SELECT id,sender_id,body,created_at FROM private_messages
                    WHERE (sender_id=:viewer AND recipient_id=:peer)
                       OR (sender_id=:peer AND recipient_id=:viewer)
                    ORDER BY id DESC LIMIT 200
                ) ORDER BY id
            """, viewer=viewer, peer=peer)
            return {"peer_id": peer, "username": interlocutor["username"],
                    "avatar_image": interlocutor["avatar_image"], "items": rows}

    def send(self, viewer, peer, body):
        with self.db.connect() as c:
            c.execute("BEGIN IMMEDIATE")
            self._peer(c, viewer, peer)
            c.execute("""
                INSERT INTO private_messages(sender_id,recipient_id,body,created_at) VALUES (?,?,?,?)
            """, (viewer, peer, body, int(time.time())))

    def settings(self, viewer):
        with self.db.connect() as c:
            profile = c.execute("SELECT school FROM campus_profiles WHERE owner_id=?", (viewer,)).fetchone()
            blocked = as_rows(c, """
                SELECT a.id peer_id,a.username FROM user_blocks b JOIN accounts a ON a.id=b.peer_id
                WHERE b.user_id=:viewer ORDER BY a.username
            """, viewer=viewer)
            avatar = c.execute("SELECT image_id FROM profile_avatars WHERE owner_id=?", (viewer,)).fetchone()
            name = c.execute("SELECT display_name FROM profile_names WHERE owner_id=?", (viewer,)).fetchone()
            return {"display_name": name["display_name"] if name else None, "school": profile["school"] if profile else "", "blocked": blocked,
                    "avatar_image": avatar["image_id"] if avatar else None}

    def set_cabinet_cover(self, owner, photo):
        with self.db.connect() as c:
            c.execute("BEGIN IMMEDIATE")
            previous = c.execute("SELECT image_id FROM cabinet_covers WHERE owner_id=?", (owner,)).fetchone()
            image = self._add_image(c, owner, photo)
            c.execute("""
                INSERT INTO cabinet_covers VALUES (?,?)
                ON CONFLICT(owner_id) DO UPDATE SET image_id=excluded.image_id
            """, (owner, image))
            if previous:
                c.execute("DELETE FROM community_images WHERE id=?", (previous["image_id"],))

    def set_avatar(self, viewer, photo):
        with self.db.connect() as c:
            c.execute("BEGIN IMMEDIATE")
            previous = c.execute("SELECT image_id FROM profile_avatars WHERE owner_id=?", (viewer,)).fetchone()
            image = self._add_image(c, viewer, photo)
            c.execute("""
                INSERT INTO profile_avatars(owner_id,image_id) VALUES (?,?)
                ON CONFLICT(owner_id) DO UPDATE SET image_id=excluded.image_id
            """, (viewer, image))
            if previous:
                c.execute("DELETE FROM community_images WHERE id=?", (previous["image_id"],))
            return image

    def set_display_name(self, viewer, name):
        with self.db.connect() as c:
            c.execute("""
                INSERT INTO profile_names VALUES (?,?)
                ON CONFLICT(owner_id) DO UPDATE SET display_name=excluded.display_name
            """, (viewer, name))

    def set_school(self, viewer, school):
        with self.db.connect() as c:
            c.execute("""
                INSERT INTO campus_profiles VALUES (?,?,?)
                ON CONFLICT(owner_id) DO UPDATE SET school=excluded.school,school_key=excluded.school_key
            """, (viewer, school, school.casefold()))

    def block(self, viewer, peer, blocked):
        if viewer == peer:
            raise Invalid
        with self.db.connect() as c:
            one(c, "SELECT id FROM accounts WHERE id=:peer", peer=peer)
            if blocked:
                c.execute("INSERT OR IGNORE INTO user_blocks VALUES (?,?)", (viewer, peer))
                c.execute("DELETE FROM friendships WHERE first_id=? AND second_id=?", tuple(sorted((viewer, peer))))
            else:
                c.execute("DELETE FROM user_blocks WHERE user_id=? AND peer_id=?", (viewer, peer))

    def report(self, viewer, kind, target, reason):
        with self.db.connect() as c:
            if kind == "cabinet":
                one(c, f"SELECT a.id FROM accounts a WHERE a.id=:id AND {VISIBLE.format(owner='a.id')}",
                    id=target, viewer=viewer)
            if kind == "listing":
                self._listing(c, viewer, target)
            if kind == "goods":
                self._goods(c, viewer, target)
            if kind == "comment":
                comment = one(c, f"""
                    SELECT goods_id FROM goods_comments m
                    WHERE m.id=:id AND {VISIBLE.format(owner="m.author_id")}
                """, id=target, viewer=viewer)
                self._goods(c, viewer, comment["goods_id"])
            if kind == "cabinet_comment":
                comment = one(c, f"""
                    SELECT owner_id FROM cabinet_comments m
                    WHERE m.id=:id AND {VISIBLE.format(owner="m.author_id")}
                """, id=target, viewer=viewer)
                self._cabinet(c, viewer, comment["owner_id"])
            c.execute("INSERT INTO community_reports(reporter_id,kind,target_id,reason) VALUES (?,?,?,?)",
                      (viewer, kind, target, reason))
