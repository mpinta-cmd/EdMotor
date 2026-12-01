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

from .auth import Db, User, require_owner, require_user
from .images import reencode_photo
from .phones import DUPLICATE_PHONE_MESSAGE, PhoneInput, normalize_phone

router = APIRouter(prefix="/profile", tags=["perfil"])
Actor = Annotated[User, Depends(require_user)]
Owner = Annotated[User, Depends(require_owner)]

BOGOTA = ZoneInfo("America/Bogota")
JPEG = "image/jpeg"
MAX_AVATAR_BYTES = 1024 * 1024
MAX_AVATAR_PIXELS = 20_000_000
MAX_AVATAR_SIDE = 512
MAX_COVER_SIDE = 1280
PROFILE_FIELDS = (
    'phone, alternate_phone AS "alternatePhone", birth_date AS "birthDate", '
    'avatar_version AS "avatarVersion", cover_version AS "coverVersion"'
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
    coverVersion: UUID | None = None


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
    data = await _read_photo_upload(request, "foto de perfil")
    return await run_in_threadpool(_save_avatar, db, user["id"], data)


async def _read_photo_upload(request: Request, label: str) -> bytearray:
    if request.headers.get("content-type", "").split(";", 1)[0].strip().lower() != JPEG:
        raise HTTPException(415, "Elige una foto en formato JPEG.")

    data = bytearray()
    async for chunk in request.stream():
        if len(data) + len(chunk) > MAX_AVATAR_BYTES:
            raise HTTPException(413, f"La {label} debe pesar como máximo 1 MB.")
        data.extend(chunk)
    return data


def _normalize_photo(data: bytearray, max_side: int, label: str) -> bytes:
    too_large = f"La {label} supera los 20 megapíxeles."
    try:
        with Image.open(BytesIO(data), formats=["JPEG"]) as image:
            if image.width * image.height > MAX_AVATAR_PIXELS:
                raise HTTPException(413, too_large)
            photo = reencode_photo(image, max_side=max_side, file_format="JPEG", quality=88)
    except Image.DecompressionBombError as error:
        raise HTTPException(413, too_large) from error
    except (UnidentifiedImageError, OSError, ValueError, SyntaxError) as error:
        raise HTTPException(415, "Elige una foto JPEG válida.") from error
    if len(photo) > MAX_AVATAR_BYTES:
        raise HTTPException(413, f"La {label} debe pesar como máximo 1 MB.")
    return photo


def _save_avatar(db: Db, user_id: int, data: bytearray) -> ProfileResponse:
    photo = _normalize_photo(data, MAX_AVATAR_SIDE, "foto de perfil")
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


@router.get("/cover", response_class=Response)
def read_cover(db: Db, owner: Owner) -> Response:
    profile = db.execute(
        "SELECT cover_data FROM user_profiles WHERE user_id = %s AND cover_data IS NOT NULL",
        (owner["id"],),
    ).fetchone()
    if profile is None:
        raise HTTPException(404, "Tu perfil aún no tiene portada.")
    return Response(profile["cover_data"], media_type=JPEG, headers={"X-Content-Type-Options": "nosniff"})


@router.put("/cover")
async def upload_cover(request: Request, db: Db, owner: Owner) -> ProfileResponse:
    data = await _read_photo_upload(request, "portada")
    return await run_in_threadpool(_save_cover, db, owner["id"], data)


def _save_cover(db: Db, owner_id: int, data: bytearray) -> ProfileResponse:
    photo = _normalize_photo(data, MAX_COVER_SIDE, "portada")
    profile = db.execute(
        f"""INSERT INTO user_profiles (user_id, cover_version, cover_data)
            VALUES (%s, %s, %s)
            ON CONFLICT (user_id) DO UPDATE SET
                cover_version = EXCLUDED.cover_version, cover_data = EXCLUDED.cover_data
            RETURNING {PROFILE_FIELDS}""",
        (owner_id, uuid4(), photo),
    ).fetchone()
    return ProfileResponse(**profile)


@router.delete("/cover")
def delete_cover(db: Db, owner: Owner) -> ProfileResponse:
    profile = db.execute(
        f"""UPDATE user_profiles SET cover_version = NULL, cover_data = NULL WHERE user_id = %s
            RETURNING {PROFILE_FIELDS}""",
        (owner["id"],),
    ).fetchone()
    return ProfileResponse(**profile) if profile is not None else ProfileResponse()
