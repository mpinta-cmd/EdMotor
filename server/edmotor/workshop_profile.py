from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException, Response
from pydantic import BaseModel, ConfigDict, Field

from .auth import Db, User, WORKSHOP, require_owner, require_user
from .phones import PhoneInput, normalize_phone
from .workshop_maps import workshop_map

router = APIRouter(prefix="/workshop-profile", tags=["perfil del taller"])
Actor = Annotated[User, Depends(require_user)]
Owner = Annotated[User, Depends(require_owner)]


class WorkshopProfileUpdate(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, str_strip_whitespace=True)

    phone: PhoneInput | None = None
    about: str | None = Field(default=None, max_length=1200)
    address: str | None = Field(default=None, max_length=240)
    showAvatar: bool = False


class WorkshopProfileResponse(BaseModel):
    displayName: str = "EdMotor"
    phone: str | None = None
    about: str | None = None
    address: str | None = None
    showAvatar: bool = False
    avatarVersion: UUID | None = None
    coverVersion: UUID | None = None


def _read_profile(db: Db) -> WorkshopProfileResponse:
    profile = db.execute(
        """
        SELECT u.display_name AS "displayName", w.phone, w.about, w.address,
            COALESCE(w.show_avatar, false) AS "showAvatar",
            CASE WHEN w.show_avatar THEN p.avatar_version END AS "avatarVersion",
            CASE WHEN w.show_avatar THEN p.cover_version END AS "coverVersion"
        FROM users u
        LEFT JOIN workshop_profiles w ON w.owner_id = u.id
        LEFT JOIN user_profiles p ON p.user_id = u.id
        WHERE u.role = %s
        """,
        (WORKSHOP,),
    ).fetchone()
    return WorkshopProfileResponse(**profile) if profile is not None else WorkshopProfileResponse()


@router.get("")
def read_workshop_profile(db: Db, _user: Actor) -> WorkshopProfileResponse:
    return _read_profile(db)


@router.put("")
def update_workshop_profile(body: WorkshopProfileUpdate, db: Db, owner: Owner) -> WorkshopProfileResponse:
    phone = normalize_phone(body.phone)
    with db.transaction():
        db.execute(
            """
            INSERT INTO workshop_profiles (owner_id, phone, about, address, show_avatar)
            VALUES (%s, %s, %s, %s, %s)
            ON CONFLICT (owner_id) DO UPDATE SET phone = EXCLUDED.phone, about = EXCLUDED.about,
                address = EXCLUDED.address, show_avatar = EXCLUDED.show_avatar
            """,
            (owner["id"], phone, body.about or None, body.address or None, body.showAvatar),
        )
        return _read_profile(db)


@router.get("/avatar", response_class=Response)
def read_workshop_avatar(db: Db, _user: Actor) -> Response:
    photo = db.execute(
        """
        SELECT p.avatar_data
        FROM users u
        JOIN workshop_profiles w ON w.owner_id = u.id
        JOIN user_profiles p ON p.user_id = u.id
        WHERE u.role = %s AND w.show_avatar AND p.avatar_data IS NOT NULL
        """,
        (WORKSHOP,),
    ).fetchone()
    if photo is None:
        raise HTTPException(404, "El taller todavía no ha publicado una foto de perfil.")
    return Response(photo["avatar_data"], media_type="image/jpeg", headers={"X-Content-Type-Options": "nosniff"})


@router.get("/cover", response_class=Response)
def read_workshop_cover(db: Db, _user: Actor) -> Response:
    photo = db.execute(
        """
        SELECT p.cover_data
        FROM users u
        JOIN workshop_profiles w ON w.owner_id = u.id
        JOIN user_profiles p ON p.user_id = u.id
        WHERE u.role = %s AND w.show_avatar AND p.cover_data IS NOT NULL
        """,
        (WORKSHOP,),
    ).fetchone()
    if photo is None:
        raise HTTPException(404, "El taller todavía no ha publicado una portada.")
    return Response(photo["cover_data"], media_type="image/jpeg", headers={"X-Content-Type-Options": "nosniff"})


@router.get("/map", response_class=Response)
def read_workshop_map(db: Db, _user: Actor) -> Response:
    address = _current_address(db)
    if address is None:
        raise HTTPException(404, "El taller todavía no ha publicado su dirección.")
    png, location, address_hash = workshop_map(db, address)
    if _current_address(db) != address:
        raise HTTPException(409, "El taller actualizó su dirección. Vuelve a cargar su perfil.")
    latitude, longitude = location.point
    return Response(
        png,
        media_type="image/png",
        headers={
            "X-EdMotor-Map-Address": address_hash,
            "X-EdMotor-Map-Point": f"{latitude:.7f},{longitude:.7f}",
            "X-EdMotor-Map-Accuracy": location.accuracy,
            "X-Content-Type-Options": "nosniff",
        },
    )


def _current_address(db: Db) -> str | None:
    row = db.execute(
        """
        SELECT w.address
        FROM workshop_profiles w JOIN users u ON u.id = w.owner_id
        WHERE u.role = %s
        """,
        (WORKSHOP,),
    ).fetchone()
    return row["address"] if row is not None else None
