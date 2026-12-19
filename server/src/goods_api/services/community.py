from base64 import b64decode
from binascii import Error

from goods_api.repositories.community import Invalid


class CommunityRules:
    @staticmethod
    def photo(encoded: str) -> bytes:
        try:
            data = b64decode(encoded, validate=True)
        except (ValueError, Error) as error:
            raise Invalid from error
        if not (4 <= len(data) <= 2 * 1024 * 1024 and
                data.startswith(b"\xff\xd8\xff") and data.endswith(b"\xff\xd9")):
            raise Invalid
        return data

    @staticmethod
    def tags(values):
        tags = {}
        for value in values:
            label = value.strip()
            if label:
                tags.setdefault(label.casefold(), label)
        if len(tags) > 5:
            raise Invalid
        return tags
