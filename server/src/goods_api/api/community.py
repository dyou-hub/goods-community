from typing import Annotated, Literal

from fastapi import APIRouter, Depends, HTTPException, Query, Response
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from pydantic import BaseModel, Field, StringConstraints

from goods_api.repositories.accounts import Account
from goods_api.repositories.community import Community
from goods_api.services.auth import Auth, InvalidCredentials
from goods_api.services.community import CommunityRules


Name = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=100)]
Note = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=1500)]
OptionalName = Annotated[str, StringConstraints(strip_whitespace=True, max_length=100)]
Photo = Annotated[str, StringConstraints(max_length=2_796_204)]


class CabinetInput(BaseModel):
    name: Name
    caption: Annotated[str, StringConstraints(strip_whitespace=True, max_length=300)] = ""
    theme: Literal["blue", "purple"] = "blue"
    tags: list[Annotated[str, StringConstraints(max_length=40)]] = Field(default_factory=list, max_length=5)
    cover_id: str | None = None
    pinned_id: str | None = None
    order: list[str] | None = None


class GoodsFields(BaseModel):
    note: Note
    title: OptionalName = ""
    work: OptionalName = ""
    character: OptionalName = ""
    category: OptionalName = ""
    tags: list[Annotated[str, StringConstraints(max_length=40)]] = Field(default_factory=list, max_length=5)


class GoodsInput(GoodsFields):
    photo: Photo


class GoodsEdit(GoodsFields):
    photo: Photo | None = None


class ListingInput(BaseModel):
    photo: Photo
    title: Name
    note: Note
    price_cents: int | None = Field(default=None, gt=0, le=100_000_000)


class TextInput(BaseModel):
    body: Note


class FavoriteInput(BaseModel):
    saved: bool


class BlockInput(BaseModel):
    blocked: bool


class SchoolInput(BaseModel):
    school: OptionalName


class ReportInput(BaseModel):
    kind: Literal["cabinet", "goods", "comment", "listing"]
    target_id: Name
    reason: Note


def community_routes(store: Community, auth: Auth) -> APIRouter:
    router = APIRouter(prefix="/community")
    bearer = HTTPBearer(auto_error=False)

    def viewer(credentials: Annotated[HTTPAuthorizationCredentials | None, Depends(bearer)]) -> Account:
        try:
            if credentials is not None:
                return auth.current(credentials.credentials)
        except InvalidCredentials:
            pass
        raise HTTPException(status_code=401, detail="SIGN_IN_REQUIRED")

    Active = Annotated[Account, Depends(viewer)]

    @router.get("/home")
    def home(user: Active, q: str = Query("", max_length=100), tag: str = Query("", max_length=40)):
        return {"cabinets": store.gallery(user.id, q.strip(), tag.strip()),
                "tags": store.tags(user.id, ""),
                "matching_tags": store.tags(user.id, q.strip()) if q.strip() else []}

    @router.get("/cabinets/{owner}")
    def cabinet(owner: str, user: Active):
        return store.cabinet(user.id, owner)

    @router.put("/cabinet")
    def save_cabinet(body: CabinetInput, user: Active):
        store.save_cabinet(user.id, body.name, body.caption, body.theme, CommunityRules.tags(body.tags),
                           body.cover_id, body.pinned_id, body.order)
        return store.cabinet(user.id, user.id)

    @router.post("/goods", status_code=201)
    def create_goods(body: GoodsInput, user: Active):
        goods = store.add_goods(user.id, CommunityRules.photo(body.photo), body.title, body.note,
                                body.work, body.character, body.category, CommunityRules.tags(body.tags))
        return {"id": goods}

    @router.get("/goods/{item}")
    def goods(item: str, user: Active):
        return store.goods(user.id, item)

    @router.put("/goods/{item}", status_code=204)
    def edit_goods(item: str, body: GoodsEdit, user: Active):
        photo = CommunityRules.photo(body.photo) if body.photo is not None else None
        store.edit_goods(user.id, item, photo, body.title, body.note, body.work, body.character,
                         body.category, CommunityRules.tags(body.tags))

    @router.post("/goods/{item}/comments", status_code=204)
    def comment(item: str, body: TextInput, user: Active):
        store.comment(user.id, item, body.body)

    @router.get("/images/{image}")
    def image(image: str, user: Active):
        return Response(store.image(user.id, image), media_type="image/jpeg",
                        headers={"Cache-Control": "private, no-store"})

    @router.get("/listings")
    def listings(user: Active, scope: Literal["public", "mine", "saved"] = "public",
                 q: str = Query("", max_length=100), campus: bool = False):
        return store.listings(user.id, scope, q.strip(), campus)

    @router.post("/listings", status_code=201)
    def publish(body: ListingInput, user: Active):
        item = store.add_listing(user.id, CommunityRules.photo(body.photo),
                                 body.title, body.note, body.price_cents)
        return {"id": item}

    @router.get("/listings/{item}")
    def listing(item: str, user: Active):
        return store.listing(user.id, item)

    @router.put("/listings/{item}/favorite", status_code=204)
    def favorite(item: str, body: FavoriteInput, user: Active):
        store.favorite(user.id, item, body.saved)

    @router.post("/listings/{item}/archive", status_code=204)
    def archive(item: str, user: Active):
        store.archive(user.id, item)

    @router.get("/threads")
    def threads(user: Active):
        return store.threads(user.id)

    @router.get("/threads/{peer}")
    def messages(peer: str, user: Active):
        return store.messages(user.id, peer)

    @router.post("/threads/{peer}", status_code=204)
    def send(peer: str, body: TextInput, user: Active):
        store.send(user.id, peer, body.body)

    @router.get("/settings")
    def settings(user: Active):
        return store.settings(user.id)

    @router.put("/settings/school", status_code=204)
    def set_school(body: SchoolInput, user: Active):
        store.set_school(user.id, body.school)

    @router.put("/blocks/{peer}", status_code=204)
    def block(peer: str, body: BlockInput, user: Active):
        store.block(user.id, peer, body.blocked)

    @router.post("/reports", status_code=204)
    def report(body: ReportInput, user: Active):
        store.report(user.id, body.kind, body.target_id, body.reason)

    return router
