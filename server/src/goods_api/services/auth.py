import hashlib
import re
import secrets
import time
from uuid import uuid4

from argon2 import PasswordHasher
from argon2.exceptions import VerifyMismatchError

from goods_api.repositories.accounts import Account, Accounts, Session


class InvalidCredentials(Exception):
    pass


class InvalidUsername(Exception):
    pass


class Auth:
    session_seconds = 7 * 24 * 60 * 60

    def __init__(self, accounts: Accounts):
        self.accounts = accounts
        self.hasher = PasswordHasher()
        self.placeholder = self.hasher.hash(secrets.token_urlsafe())

    @staticmethod
    def digest(token: str) -> str:
        return hashlib.sha256(token.encode()).hexdigest()

    def new_session(self) -> tuple[str, Session]:
        token = secrets.token_urlsafe(32)
        return token, Session(self.digest(token), int(time.time()) + self.session_seconds)

    def register(self, username: str, password: str) -> tuple[Account, str]:
        display_name = username.strip()
        if not re.fullmatch(r"[A-Za-z0-9_]+", display_name):
            raise InvalidUsername
        account = Account(uuid4().hex, display_name, self.hasher.hash(password))
        token, session = self.new_session()
        self.accounts.register(account, display_name.casefold(), session)
        return account, token

    def login(self, username: str, password: str) -> tuple[Account, str]:
        account = self.accounts.by_name(username.strip().casefold())
        try:
            self.hasher.verify(account.password_hash if account else self.placeholder, password)
        except VerifyMismatchError as error:
            raise InvalidCredentials from error
        if account is None:
            raise InvalidCredentials
        token, session = self.new_session()
        self.accounts.add_session(account.id, session)
        return account, token

    def current(self, token: str) -> Account:
        account = self.accounts.by_session(self.digest(token), int(time.time()))
        if account is None:
            raise InvalidCredentials
        return account

    def change_password(self, account: Account, current: str, replacement: str):
        try:
            self.hasher.verify(account.password_hash, current)
        except VerifyMismatchError as error:
            raise InvalidCredentials from error
        if not self.accounts.replace_password(account.id, account.password_hash, self.hasher.hash(replacement)):
            raise InvalidCredentials

    def logout(self, token: str) -> None:
        self.accounts.revoke(self.digest(token))
