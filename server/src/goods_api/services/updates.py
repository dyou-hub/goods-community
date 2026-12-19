import json
from pathlib import Path

from pydantic import BaseModel, Field


class AndroidRelease(BaseModel):
    version_code: int = Field(gt=0)
    version_name: str = Field(min_length=1, max_length=100)
    sha256: str = Field(pattern=r"^[0-9a-f]{64}$")
    size: int = Field(gt=0, le=268435456)

    @property
    def filename(self) -> str:
        return f"{self.version_code}-{self.sha256}.apk"


def latest_release(directory: Path) -> AndroidRelease | None:
    try:
        data = json.loads((directory / "latest.json").read_text())
    except FileNotFoundError:
        return None
    return AndroidRelease.model_validate(data)
