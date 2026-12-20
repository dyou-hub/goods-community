from goods_api.repositories.community import Community, Missing, VISIBLE, as_rows, one


class Inbox:
    def __init__(self, community: Community):
        self.community = community
        self.db = community.db

    def summary(self, viewer):
        with self.db.connect() as c:
            goods = as_rows(c, f"""
                WITH visible_comments AS (
                    SELECT m.id,m.goods_id,m.body,m.author_id
                    FROM goods_comments m JOIN goods g ON g.id=m.goods_id
                    WHERE g.owner_id=:viewer AND m.author_id<>:viewer
                      AND {VISIBLE.format(owner="m.author_id")}
                ), grouped AS (
                    SELECT m.goods_id,MAX(m.id) latest,
                           SUM(m.id>COALESCE(r.last_id,0)) unread
                    FROM visible_comments m
                    LEFT JOIN goods_comment_reads r ON r.goods_id=m.goods_id
                    GROUP BY m.goods_id
                )
                SELECT g.id goods_id,g.title,g.note,g.image_id,m.body,a.username,grouped.unread
                FROM grouped JOIN goods g ON g.id=grouped.goods_id
                JOIN visible_comments m ON m.id=grouped.latest JOIN accounts a ON a.id=m.author_id
                ORDER BY grouped.latest DESC
            """, viewer=viewer)
            requests = as_rows(c, f"""
                SELECT a.id peer_id,a.username,av.image_id avatar_image
                FROM friendships f JOIN accounts a ON a.id=f.requester_id
                LEFT JOIN profile_avatars av ON av.owner_id=a.id
                WHERE :viewer IN (f.first_id,f.second_id) AND f.accepted=0
                  AND f.requester_id<>:viewer AND {VISIBLE.format(owner="a.id")}
                ORDER BY f.rowid DESC
            """, viewer=viewer)
            return {"threads": self.community.threads(viewer), "goods": goods, "requests": requests,
                    "friends": self.friends(viewer)}

    def read_chat(self, viewer, peer, through):
        with self.db.connect() as c:
            c.execute("BEGIN IMMEDIATE")
            self.community._peer(c, viewer, peer)
            c.execute("""
                INSERT INTO chat_reads(reader_id,peer_id,last_id)
                SELECT :viewer,:peer,COALESCE(MAX(id),0) FROM private_messages
                WHERE sender_id=:peer AND recipient_id=:viewer AND id<=:through
                ON CONFLICT(reader_id,peer_id) DO UPDATE SET last_id=MAX(last_id,excluded.last_id)
            """, {"viewer": viewer, "peer": peer, "through": through})

    def read_goods(self, viewer, item, through):
        with self.db.connect() as c:
            c.execute("BEGIN IMMEDIATE")
            one(c, "SELECT id FROM goods WHERE id=:id AND owner_id=:viewer", id=item, viewer=viewer)
            c.execute("""
                INSERT INTO goods_comment_reads(goods_id,last_id)
                SELECT :item,COALESCE(MAX(id),0) FROM goods_comments WHERE goods_id=:item AND id<=:through
                ON CONFLICT(goods_id) DO UPDATE SET last_id=MAX(last_id,excluded.last_id)
            """, {"item": item, "through": through})

    def friends(self, viewer):
        with self.db.connect() as c:
            return as_rows(c, f"""
                SELECT a.id peer_id,a.username,av.image_id avatar_image,n.display_name
                FROM friendships f JOIN accounts a ON a.id=CASE
                    WHEN f.first_id=:viewer THEN f.second_id ELSE f.first_id END
                LEFT JOIN profile_avatars av ON av.owner_id=a.id
                LEFT JOIN profile_names n ON n.owner_id=a.id
                WHERE :viewer IN (f.first_id,f.second_id) AND f.accepted=1 AND {VISIBLE.format(owner="a.id")}
                ORDER BY COALESCE(n.display_name,a.username) COLLATE NOCASE,a.id
            """, viewer=viewer)

    def search_people(self, viewer, query):
        with self.db.connect() as c:
            return as_rows(c, f"""
                SELECT a.id peer_id,a.username,av.image_id avatar_image,n.display_name,
                       CASE WHEN f.accepted=1 THEN 'accepted'
                            WHEN f.requester_id=:viewer THEN 'outgoing'
                            WHEN f.requester_id IS NOT NULL THEN 'incoming' END friendship
                FROM accounts a
                LEFT JOIN profile_names n ON n.owner_id=a.id
                LEFT JOIN profile_avatars av ON av.owner_id=a.id
                LEFT JOIN friendships f ON f.first_id=MIN(:viewer,a.id) AND f.second_id=MAX(:viewer,a.id)
                WHERE a.id<>:viewer AND {VISIBLE.format(owner="a.id")}
                  AND (:query='' OR instr(a.username_key,:query)>0 OR instr(lower(n.display_name),:query)>0)
                ORDER BY (a.username_key=:query OR lower(n.display_name)=:query) DESC,
                         COALESCE(n.display_name,a.username) COLLATE NOCASE,a.id
                LIMIT 50
            """, viewer=viewer, query=query.strip().casefold())

    def friendship(self, viewer, peer):
        if viewer == peer:
            return None
        with self.db.connect() as c:
            first, second = sorted((viewer, peer))
            row = c.execute("""
                SELECT requester_id,accepted FROM friendships WHERE first_id=? AND second_id=?
            """, (first, second)).fetchone()
            if not row:
                return None
            if row["accepted"]:
                return "accepted"
            return "outgoing" if row["requester_id"] == viewer else "incoming"

    def request_friend(self, viewer, peer):
        with self.db.connect() as c:
            c.execute("BEGIN IMMEDIATE")
            self.community._peer(c, viewer, peer)
            first, second = sorted((viewer, peer))
            c.execute("""
                INSERT INTO friendships(first_id,second_id,requester_id) VALUES (?,?,?)
                ON CONFLICT(first_id,second_id) DO NOTHING
            """, (first, second, viewer))

    def respond(self, viewer, peer, accepted):
        with self.db.connect() as c:
            c.execute("BEGIN IMMEDIATE")
            self.community._peer(c, viewer, peer)
            first, second = sorted((viewer, peer))
            params = (first, second, peer)
            if accepted:
                changed = c.execute("""
                    UPDATE friendships SET accepted=1
                    WHERE first_id=? AND second_id=? AND requester_id=?
                """, params)
            else:
                changed = c.execute("""
                    DELETE FROM friendships
                    WHERE first_id=? AND second_id=? AND requester_id=? AND accepted=0
                """, params)
            if not changed.rowcount:
                raise Missing
