from typing import Annotated, Literal

from fastapi import APIRouter, Depends, HTTPException, Query, Response
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from pydantic import BaseModel, Field, StringConstraints

from goods_api.repositories.accounts import Account
from goods_api.repositories.community import Community
from goods_api.repositories.inbox import Inbox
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


class GoodsInputPhoto(BaseModel):
    photo: Photo


class PhotoFields(BaseModel):
    photo: Photo | None = None
    photos: list[Photo] | None = Field(default=None, min_length=1, max_length=5)

    def decoded_photos(self, *, required: bool = True) -> list[bytes] | None:
        if self.photos is not None and self.photo is not None:
            raise HTTPException(status_code=422, detail="Use either photo or photos")
        if self.photos is not None:
            return [CommunityRules.photo(photo) for photo in self.photos]
        if self.photo is not None:
            return [CommunityRules.photo(self.photo)]
        if required:
            raise HTTPException(status_code=422, detail="Provide one to five photos")
        return None


class GoodsFields(PhotoFields):
    note: Note
    title: OptionalName = ""
    work: OptionalName = ""
    character: OptionalName = ""
    category: OptionalName = ""
    tags: list[Annotated[str, StringConstraints(max_length=40)]] = Field(default_factory=list, max_length=5)


class ListingInput(PhotoFields):
    title: Name
    note: Note
    price_cents: int | None = Field(default=None, gt=0, le=100_000_000)


class TextInput(BaseModel):
    body: Note


class ReadInput(BaseModel):
    through: int = Field(ge=1, le=2**63 - 1)


class FriendResponse(BaseModel):
    accepted: bool


class FavoriteInput(BaseModel):
    saved: bool


class LikeInput(BaseModel):
    liked: bool


class BlockInput(BaseModel):
    blocked: bool


class AvatarInput(BaseModel):
    photo: Annotated[str, StringConstraints(max_length=1_398_104)]


class DisplayNameInput(BaseModel):
    display_name: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=40)]


class PasswordInput(BaseModel):
    current_password: str = Field(min_length=1, max_length=256)
    new_password: str = Field(min_length=1, max_length=256)


class SchoolInput(BaseModel):
    school: OptionalName


class ReportInput(BaseModel):
    kind: Literal["cabinet", "goods", "comment", "listing", "cabinet_comment"]
    target_id: Name
    reason: Note


def community_routes(store: Community, auth: Auth) -> APIRouter:
    router = APIRouter(prefix="/community")
    inbox = Inbox(store)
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

    @router.get("/feed")
    def feed(user: Active, q: str = Query("", max_length=100), tag: str = Query("", max_length=40),
             sort: Literal["latest", "popular"] = "latest"):
        query = q.strip()
        return {"sort": sort, "goods": store.goods_feed(user.id, query, tag.strip(), sort),
                "tags": store.goods_tags(user.id, ""),
                "matching_tags": store.goods_tags(user.id, query) if query else []}

    @router.get("/cabinets/{owner}")
    def cabinet(owner: str, user: Active):
        cabinet = store.cabinet(user.id, owner)
        cabinet["friendship"] = inbox.friendship(user.id, owner)
        return cabinet

    @router.post("/cabinets/{owner}/comments", status_code=204)
    def comment_on_cabinet(owner: str, body: TextInput, user: Active):
        store.comment_on_cabinet(user.id, owner, body.body)

    @router.put("/cabinet/cover", status_code=204)
    def save_cover(body: GoodsInputPhoto, user: Active):
        store.set_cabinet_cover(user.id, CommunityRules.photo(body.photo))

    @router.put("/cabinet")
    def save_cabinet(body: CabinetInput, user: Active):
        store.save_cabinet(user.id, body.name, body.caption, body.theme, CommunityRules.tags(body.tags),
                           body.cover_id, body.pinned_id, body.order)
        return store.cabinet(user.id, user.id)

    @router.post("/goods", status_code=201)
    def create_goods(body: GoodsFields, user: Active):
        goods = store.add_goods(user.id, body.decoded_photos(), body.title, body.note,
                                body.work, body.character, body.category, CommunityRules.tags(body.tags))
        return {"id": goods}

    @router.get("/goods/{item}")
    def goods(item: str, user: Active):
        return store.goods(user.id, item)

    @router.put("/goods/{item}", status_code=204)
    def edit_goods(item: str, body: GoodsFields, user: Active):
        store.edit_goods(user.id, item, body.decoded_photos(required=False), body.title, body.note, body.work, body.character,
                         body.category, CommunityRules.tags(body.tags))

    @router.delete("/goods/{item}", status_code=204)
    def delete_goods(item: str, user: Active):
        store.delete_goods(user.id, item)

    @router.put("/goods/{item}/like", status_code=204)
    def like_goods(item: str, body: LikeInput, user: Active):
        store.like_goods(user.id, item, body.liked)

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
        item = store.add_listing(user.id, body.decoded_photos(),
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

    @router.get("/inbox")
    def inbox_summary(user: Active):
        return inbox.summary(user.id)

    @router.get("/people")
    def people(user: Active, q: str = Query("", max_length=100)):
        return inbox.search_people(user.id, q)

    @router.put("/friends/{peer}/request", status_code=204)
    def request_friend(peer: str, user: Active):
        inbox.request_friend(user.id, peer)

    @router.put("/friends/{peer}/response", status_code=204)
    def respond_to_friend(peer: str, body: FriendResponse, user: Active):
        inbox.respond(user.id, peer, body.accepted)

    @router.put("/threads/{peer}/read", status_code=204)
    def read_thread(peer: str, body: ReadInput, user: Active):
        inbox.read_chat(user.id, peer, body.through)

    @router.put("/goods/{item}/comments/read", status_code=204)
    def read_goods_comments(item: str, body: ReadInput, user: Active):
        inbox.read_goods(user.id, item, body.through)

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

    @router.put("/settings/avatar")
    def set_avatar(body: AvatarInput, user: Active):
        return {"id": store.set_avatar(user.id, CommunityRules.photo(body.photo))}

    @router.put("/settings/name", status_code=204)
    def set_name(body: DisplayNameInput, user: Active):
        store.set_display_name(user.id, body.display_name)

    @router.put("/settings/password", status_code=204)
    def change_password(body: PasswordInput, user: Active):
        try:
            auth.change_password(user, body.current_password, body.new_password)
        except InvalidCredentials as error:
            raise HTTPException(status_code=400, detail="INCORRECT_PASSWORD") from error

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
