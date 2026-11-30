import re
from typing import Annotated

from fastapi import HTTPException
from pydantic import StringConstraints

PhoneInput = Annotated[str, StringConstraints(strict=True, strip_whitespace=True, max_length=48)]
DUPLICATE_PHONE_MESSAGE = "El número alternativo debe ser distinto del principal."
_COLOMBIAN_MOBILE = re.compile(r"3[0-9]{9}")
_PHONE = re.compile(r"3[0-9]{9}|\+[1-9][0-9]{6,14}")


def normalize_phone(value: str | None) -> str | None:
    if not value:
        return None
    compact = re.sub(r"[\s()-]", "", value)
    if _PHONE.fullmatch(compact) is None:
        raise HTTPException(422, "Escribe un celular colombiano de 10 dígitos o un número internacional con +.")
    return compact


def ensure_distinct_phones(primary: str | None, alternate: str | None) -> None:
    if primary is not None and alternate is not None and _international(primary) == _international(alternate):
        raise HTTPException(422, DUPLICATE_PHONE_MESSAGE)


def _international(phone: str) -> str:
    return "+57" + phone if _COLOMBIAN_MOBILE.fullmatch(phone) else phone
