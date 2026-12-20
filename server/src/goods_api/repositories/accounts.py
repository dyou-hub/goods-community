from dataclasses import dataclass
import sqlite3

from goods_api.db.database import Database


@dataclass(frozen=True)
class Account:
    id: str
    username: str
    password_hash: str


@dataclass(frozen=True)
class Session:
    digest: str
    expires_at: int


class UsernameTaken(Exception):
    pass


class Accounts:
    def __init__(self, database: Database):
        self.database = database

    def register(self, account: Account, username_key: str, session: Session) -> None:
        with self.database.connect() as connection:
            inserted = connection.execute(
                """INSERT INTO accounts (id, username, username_key, password_hash)
                   VALUES (?, ?, ?, ?) ON CONFLICT(username_key) DO NOTHING""",
                (account.id, account.username, username_key, account.password_hash),
            )
            if inserted.rowcount == 0:
                raise UsernameTaken
            connection.execute(
                "INSERT INTO cabinets (owner_id, name) VALUES (?, ?)",
                (account.id, f"{account.username}的掌柜"),
            )
            self._insert_session(connection, account.id, session)

    def by_name(self, username_key: str) -> Account | None:
        with self.database.connect() as connection:
            row = connection.execute(
                "SELECT id, username, password_hash FROM accounts WHERE username_key = ?",
                (username_key,),
            ).fetchone()
        return Account(**row) if row else None

    def add_session(self, user_id: str, session: Session) -> None:
        with self.database.connect() as connection:
            self._insert_session(connection, user_id, session)

    @staticmethod
    def _insert_session(connection: sqlite3.Connection, user_id: str, session: Session) -> None:
        connection.execute(
            "INSERT INTO sessions (token_digest, user_id, expires_at) VALUES (?, ?, ?)",
            (session.digest, user_id, session.expires_at),
        )

    def by_session(self, digest: str, now: int) -> Account | None:
        with self.database.connect() as connection:
            row = connection.execute(
                """SELECT a.id, a.username, a.password_hash FROM accounts a
                   JOIN sessions s ON s.user_id = a.id
                   WHERE s.token_digest = ? AND s.expires_at > ?""",
                (digest, now),
            ).fetchone()
        return Account(**row) if row else None

    def replace_password(self, user_id, previous_hash, password_hash):
        with self.database.connect() as c:
            return c.execute("""
                UPDATE accounts SET password_hash=? WHERE id=? AND password_hash=?
            """, (password_hash, user_id, previous_hash)).rowcount == 1

    def revoke(self, digest: str) -> None:
        with self.database.connect() as connection:
            connection.execute("DELETE FROM sessions WHERE token_digest = ?", (digest,))
