import re
from datetime import date, datetime
from io import BytesIO
from typing import Annotated
from uuid import UUID, uuid4
from zoneinfo import ZoneInfo

from fastapi import APIRouter, Depends, HTTPException, Request, Response
from PIL import Image, UnidentifiedImageError
from psycopg.errors import CheckViolation
from pydantic import BaseModel, ConfigDict, Field
from starlette.concurrency import run_in_threadpool

from .auth import Db, User, require_user
from .images import reencode_photo
from .phones import DUPLICATE_PHONE_MESSAGE, PhoneInput, normalize_phone

router = APIRouter(prefix="/profile", tags=["perfil"])
Actor = Annotated[User, Depends(require_user)]

BOGOTA = ZoneInfo("America/Bogota")
JPEG = "image/jpeg"
MAX_AVATAR_BYTES = 1024 * 1024
MAX_AVATAR_PIXELS = 20_000_000
MAX_AVATAR_SIDE = 512
PROFILE_FIELDS = (
    'phone, alternate_phone AS "alternatePhone", birth_date AS "birthDate", avatar_version AS "avatarVersion"'
)


class ProfileUpdate(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, str_strip_whitespace=True)

    phone: PhoneInput | None = None
    alternatePhone: PhoneInput | None = None
    birthDate: str | None = Field(default=None, max_length=10)


class ProfileResponse(BaseModel):
    phone: str | None = None
    alternatePhone: str | None = None
    birthDate: date | None = None
    avatarVersion: UUID | None = None


def _birth_date(value: str | None) -> date | None:
    if not value:
        return None
    invalid = "Escribe una fecha de nacimiento válida."
    if re.fullmatch(r"[0-9]{4}-[0-9]{2}-[0-9]{2}", value) is None:
        raise HTTPException(422, invalid)
    try:
        parsed = date.fromisoformat(value)
    except ValueError as error:
        raise HTTPException(422, invalid) from error
    if parsed > datetime.now(BOGOTA).date():
        raise HTTPException(422, "La fecha de nacimiento no puede ser futura.")
    return parsed


@router.get("")
def read_profile(db: Db, user: Actor) -> ProfileResponse:
    profile = db.execute(
        f"SELECT {PROFILE_FIELDS} FROM user_profiles WHERE user_id = %s",
        (user["id"],),
    ).fetchone()
    return ProfileResponse(**profile) if profile is not None else ProfileResponse()


@router.put("")
def update_profile(body: ProfileUpdate, db: Db, user: Actor) -> ProfileResponse:
    try:
        profile = db.execute(
            f"""INSERT INTO user_profiles (user_id, phone, alternate_phone, birth_date)
                VALUES (%s, %s, %s, %s)
                ON CONFLICT (user_id) DO UPDATE SET
                    phone = EXCLUDED.phone,
                    alternate_phone = CASE WHEN %s THEN EXCLUDED.alternate_phone ELSE user_profiles.alternate_phone END,
                    birth_date = EXCLUDED.birth_date
                RETURNING {PROFILE_FIELDS}""",
            (
                user["id"], normalize_phone(body.phone), normalize_phone(body.alternatePhone),
                _birth_date(body.birthDate), "alternatePhone" in body.model_fields_set,
            ),
        ).fetchone()
    except CheckViolation as error:
        if error.diag.constraint_name != "user_profiles_distinct_phones":
            raise
        raise HTTPException(422, DUPLICATE_PHONE_MESSAGE) from error
    return ProfileResponse(**profile)


@router.get("/avatar", response_class=Response)
def read_avatar(db: Db, user: Actor) -> Response:
    profile = db.execute(
        "SELECT avatar_data FROM user_profiles WHERE user_id = %s AND avatar_data IS NOT NULL",
        (user["id"],),
    ).fetchone()
    if profile is None:
        raise HTTPException(404, "Tu perfil aún no tiene foto.")
    return Response(profile["avatar_data"], media_type=JPEG, headers={"X-Content-Type-Options": "nosniff"})


@router.put("/avatar")
async def upload_avatar(request: Request, db: Db, user: Actor) -> ProfileResponse:
    if request.headers.get("content-type", "").split(";", 1)[0].strip().lower() != JPEG:
        raise HTTPException(415, "Elige una foto en formato JPEG.")

    data = bytearray()
    async for chunk in request.stream():
        if len(data) + len(chunk) > MAX_AVATAR_BYTES:
            raise HTTPException(413, "La foto de perfil debe pesar como máximo 1 MB.")
        data.extend(chunk)
    return await run_in_threadpool(_save_avatar, db, user["id"], data)


def _save_avatar(db: Db, user_id: int, data: bytearray) -> ProfileResponse:
    too_large = "La foto de perfil supera los 20 megapíxeles."
    try:
        with Image.open(BytesIO(data), formats=["JPEG"]) as image:
            if image.width * image.height > MAX_AVATAR_PIXELS:
                raise HTTPException(413, too_large)
            photo = reencode_photo(image, max_side=MAX_AVATAR_SIDE, file_format="JPEG", quality=88)
    except Image.DecompressionBombError as error:
        raise HTTPException(413, too_large) from error
    except (UnidentifiedImageError, OSError, ValueError, SyntaxError) as error:
        raise HTTPException(415, "Elige una foto JPEG válida.") from error
    if len(photo) > MAX_AVATAR_BYTES:
        raise HTTPException(413, "La foto de perfil debe pesar como máximo 1 MB.")

    profile = db.execute(
        f"""INSERT INTO user_profiles (user_id, avatar_version, avatar_data)
            VALUES (%s, %s, %s)
            ON CONFLICT (user_id) DO UPDATE SET
                avatar_version = EXCLUDED.avatar_version, avatar_data = EXCLUDED.avatar_data
            RETURNING {PROFILE_FIELDS}""",
        (user_id, uuid4(), photo),
    ).fetchone()
    return ProfileResponse(**profile)


@router.delete("/avatar")
def delete_avatar(db: Db, user: Actor) -> ProfileResponse:
    profile = db.execute(
        f"""UPDATE user_profiles SET avatar_version = NULL, avatar_data = NULL WHERE user_id = %s
            RETURNING {PROFILE_FIELDS}""",
        (user["id"],),
    ).fetchone()
    return ProfileResponse(**profile) if profile is not None else ProfileResponse()
