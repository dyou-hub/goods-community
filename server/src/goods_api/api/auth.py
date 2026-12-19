from typing import Annotated

from fastapi import APIRouter, Depends, HTTPException, Response
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from pydantic import BaseModel, Field

from goods_api.repositories.accounts import Account, UsernameTaken
from goods_api.services.auth import Auth, InvalidCredentials, InvalidUsername


class Credentials(BaseModel):
    username: str = Field(min_length=1, max_length=64)
    password: str = Field(min_length=1, max_length=256)


class Profile(BaseModel):
    id: str
    username: str

    @classmethod
    def from_account(cls, account: Account) -> "Profile":
        return cls(id=account.id, username=account.username)


class Authenticated(BaseModel):
    user: Profile
    token: str


def auth_routes(auth: Auth) -> APIRouter:
    router = APIRouter(prefix="/auth")
    bearer = HTTPBearer(auto_error=False)

    def token_from(
        credentials: Annotated[HTTPAuthorizationCredentials | None, Depends(bearer)],
    ) -> str:
        if credentials is None:
            raise HTTPException(status_code=401, detail="SIGN_IN_REQUIRED")
        return credentials.credentials

    @router.post("/register", status_code=201)
    def register(body: Credentials) -> Authenticated:
        try:
            user, token = auth.register(body.username, body.password)
        except UsernameTaken as error:
            raise HTTPException(status_code=409, detail="USERNAME_TAKEN") from error
        except InvalidUsername as error:
            raise HTTPException(status_code=422, detail="INVALID_USERNAME") from error
        return Authenticated(user=Profile.from_account(user), token=token)

    @router.post("/login")
    def login(body: Credentials) -> Authenticated:
        try:
            user, token = auth.login(body.username, body.password)
        except InvalidCredentials as error:
            raise HTTPException(status_code=401, detail="INVALID_CREDENTIALS") from error
        return Authenticated(user=Profile.from_account(user), token=token)

    @router.get("/me")
    def me(token: Annotated[str, Depends(token_from)]) -> Profile:
        try:
            return Profile.from_account(auth.current(token))
        except InvalidCredentials as error:
            raise HTTPException(status_code=401, detail="SIGN_IN_REQUIRED") from error

    @router.post("/logout", status_code=204)
    def logout(token: Annotated[str, Depends(token_from)]) -> Response:
        auth.logout(token)
        return Response(status_code=204)

    return router
