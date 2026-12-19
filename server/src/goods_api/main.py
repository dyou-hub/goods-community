from contextlib import asynccontextmanager
import os
from pathlib import Path

from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse

from goods_api.api.auth import auth_routes
from goods_api.api.community import community_routes
from goods_api.api.updates import update_routes
from goods_api.db.database import Database
from goods_api.repositories.accounts import Accounts
from goods_api.repositories.community import Community, Invalid, Missing
from goods_api.services.auth import Auth


def create_app(database_path: Path | None = None, updates_path: Path | None = None) -> FastAPI:
    database = Database(database_path or Path(os.getenv("GOODS_DATABASE", "data/goods.sqlite3")))

    @asynccontextmanager
    async def lifespan(_app: FastAPI):
        database.initialize()
        yield

    app = FastAPI(title="Goods Community", lifespan=lifespan)
    auth = Auth(Accounts(database))
    app.include_router(auth_routes(auth), prefix="/api/v1")
    app.include_router(community_routes(Community(database), auth), prefix="/api/v1")

    @app.exception_handler(Missing)
    def missing(_request: Request, _exception: Missing):
        return JSONResponse({"detail": "NOT_FOUND"}, status_code=404)

    @app.exception_handler(Invalid)
    def invalid(_request: Request, _exception: Invalid):
        return JSONResponse({"detail": "INVALID_INPUT"}, status_code=422)

    releases = updates_path or Path(os.getenv("GOODS_UPDATES_DIR", "data/updates"))
    app.include_router(update_routes(releases), prefix="/api/v1")

    @app.get("/health")
    def health() -> dict[str, str]:
        return {"status": "ok"}

    return app
