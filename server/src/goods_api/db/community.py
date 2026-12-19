COMMUNITY_SCHEMA = """
CREATE TABLE IF NOT EXISTS cabinet_details (
    owner_id TEXT PRIMARY KEY REFERENCES accounts(id),
    caption TEXT NOT NULL DEFAULT '',
    theme TEXT NOT NULL DEFAULT 'blue',
    cover_id TEXT,
    pinned_id TEXT
);
CREATE TABLE IF NOT EXISTS cabinet_tags (
    owner_id TEXT NOT NULL REFERENCES accounts(id),
    tag TEXT NOT NULL,
    tag_key TEXT NOT NULL,
    PRIMARY KEY (owner_id, tag_key)
);
CREATE TABLE IF NOT EXISTS campus_profiles (
    owner_id TEXT PRIMARY KEY REFERENCES accounts(id),
    school TEXT NOT NULL,
    school_key TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS community_images (
    id TEXT PRIMARY KEY,
    owner_id TEXT NOT NULL REFERENCES accounts(id),
    content BLOB NOT NULL
);
CREATE TABLE IF NOT EXISTS profile_avatars (
    owner_id TEXT PRIMARY KEY REFERENCES accounts(id),
    image_id TEXT NOT NULL UNIQUE REFERENCES community_images(id)
);
CREATE TABLE IF NOT EXISTS goods (
    id TEXT PRIMARY KEY,
    owner_id TEXT NOT NULL REFERENCES accounts(id),
    image_id TEXT NOT NULL REFERENCES community_images(id),
    title TEXT NOT NULL,
    note TEXT NOT NULL,
    work TEXT NOT NULL,
    character TEXT NOT NULL,
    category TEXT NOT NULL,
    position INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS goods_photos (
    goods_id TEXT NOT NULL REFERENCES goods(id),
    position INTEGER NOT NULL CHECK (position BETWEEN 1 AND 4),
    image_id TEXT NOT NULL REFERENCES community_images(id),
    PRIMARY KEY (goods_id, position)
);
CREATE INDEX IF NOT EXISTS goods_photos_image ON goods_photos(image_id);
CREATE TABLE IF NOT EXISTS goods_tags (
    goods_id TEXT NOT NULL REFERENCES goods(id),
    tag TEXT NOT NULL,
    tag_key TEXT NOT NULL,
    PRIMARY KEY (goods_id, tag_key)
);
CREATE TABLE IF NOT EXISTS cabinet_comments (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    owner_id TEXT NOT NULL REFERENCES cabinets(owner_id),
    author_id TEXT NOT NULL REFERENCES accounts(id),
    body TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS cabinet_comments_by_owner ON cabinet_comments(owner_id, id);
CREATE TABLE IF NOT EXISTS goods_comments (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    goods_id TEXT NOT NULL REFERENCES goods(id),
    author_id TEXT NOT NULL REFERENCES accounts(id),
    body TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS listings (
    id TEXT PRIMARY KEY,
    seller_id TEXT NOT NULL REFERENCES accounts(id),
    image_id TEXT NOT NULL REFERENCES community_images(id),
    title TEXT NOT NULL,
    note TEXT NOT NULL,
    price_cents INTEGER,
    archived INTEGER NOT NULL DEFAULT 0,
    created_at INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS listing_photos (
    listing_id TEXT NOT NULL REFERENCES listings(id),
    position INTEGER NOT NULL CHECK (position BETWEEN 1 AND 4),
    image_id TEXT NOT NULL REFERENCES community_images(id),
    PRIMARY KEY (listing_id, position)
);
CREATE INDEX IF NOT EXISTS listing_photos_image ON listing_photos(image_id);
CREATE TABLE IF NOT EXISTS listing_favorites (
    user_id TEXT NOT NULL REFERENCES accounts(id),
    listing_id TEXT NOT NULL REFERENCES listings(id),
    PRIMARY KEY (user_id, listing_id)
);
CREATE TABLE IF NOT EXISTS private_messages (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    sender_id TEXT NOT NULL REFERENCES accounts(id),
    recipient_id TEXT NOT NULL REFERENCES accounts(id),
    body TEXT NOT NULL,
    created_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS message_pair ON private_messages(sender_id, recipient_id, id);
CREATE INDEX IF NOT EXISTS goods_by_owner ON goods(owner_id, position);
CREATE INDEX IF NOT EXISTS comments_by_goods ON goods_comments(goods_id, id);
CREATE TABLE IF NOT EXISTS user_blocks (
    user_id TEXT NOT NULL REFERENCES accounts(id),
    peer_id TEXT NOT NULL REFERENCES accounts(id),
    PRIMARY KEY (user_id, peer_id)
);
CREATE TABLE IF NOT EXISTS community_reports (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    reporter_id TEXT NOT NULL REFERENCES accounts(id),
    kind TEXT NOT NULL,
    target_id TEXT NOT NULL,
    reason TEXT NOT NULL
);
"""
