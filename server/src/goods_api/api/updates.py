from pathlib import Path
from typing import Annotated

from fastapi import APIRouter, HTTPException, Path as RoutePath, Response
from fastapi.responses import FileResponse

from goods_api.services.updates import AndroidRelease, latest_release


def update_routes(directory: Path) -> APIRouter:
    router = APIRouter(prefix="/updates/android")

    @router.get("", response_model=AndroidRelease, responses={204: {"description": "No release"}})
    def latest(response: Response):
        release = latest_release(directory)
        if release is None:
            return Response(status_code=204, headers={"Cache-Control": "no-store"})
        if not (directory / release.filename).is_file():
            raise HTTPException(status_code=503, detail="UPDATE_UNAVAILABLE")
        response.headers["Cache-Control"] = "no-store"
        return release

    @router.get("/{version_code}/{sha256}.apk")
    def apk(
        version_code: Annotated[int, RoutePath(gt=0)],
        sha256: Annotated[str, RoutePath(pattern=r"^[0-9a-f]{64}$")],
    ):
        path = directory / f"{version_code}-{sha256}.apk"
        if not path.is_file():
            raise HTTPException(status_code=404, detail="UPDATE_UNAVAILABLE")
        return FileResponse(path, media_type="application/vnd.android.package-archive",
                            filename=f"goods-{version_code}.apk")

    return router
