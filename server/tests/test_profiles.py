import os
import secrets
from datetime import datetime, timedelta
from io import BytesIO
from pathlib import Path
from uuid import UUID

import psycopg
import pytest
from fastapi.testclient import TestClient
from PIL import Image
from psycopg import sql
from psycopg.conninfo import conninfo_to_dict, make_conninfo

from edmotor.auth import bootstrap_owner
from edmotor.db import SQL_DIRECTORY, migrate, open_database
from edmotor.profiles import BOGOTA, MAX_AVATAR_BYTES


AUTH = "/api/v1/auth"
PROFILE = "/api/v1/profile"
AVATAR = f"{PROFILE}/avatar"
EMPTY_PROFILE = {"phone": None, "birthDate": None, "avatarVersion": None}
PROFILE_MIGRATION = "012_user_profiles.sql"


def _authorize(response, expected_status):
    assert response.status_code == expected_status
    return {"Authorization": f"Bearer {response.json()['token']}"}


@pytest.fixture
def accounts(monkeypatch: pytest.MonkeyPatch, tmp_path: Path):
    dsn = os.environ.get("EDMOTOR_TEST_DATABASE_URL")
    if not dsn:
        pytest.skip("Define EDMOTOR_TEST_DATABASE_URL para un PostgreSQL de prueba.")
    if conninfo_to_dict(dsn).get("host") not in {"127.0.0.1", "localhost", "::1"}:
        raise ValueError("Estas pruebas requieren un PostgreSQL desechable local.")
    from edmotor.main import app

    schema_name = f"edmotor_profiles_{secrets.token_hex(8)}"
    schema = sql.Identifier(schema_name)
    with psycopg.connect(dsn, autocommit=True) as admin:
        admin.execute(sql.SQL("CREATE SCHEMA {}").format(schema))
        try:
            monkeypatch.setenv("EDMOTOR_DATABASE_URL", make_conninfo(dsn, options=f"-csearch_path={schema_name}"))
            for migration in SQL_DIRECTORY.glob("*.sql"):
                if migration.name < PROFILE_MIGRATION:
                    (tmp_path / migration.name).write_bytes(migration.read_bytes())
            password = secrets.token_urlsafe(24)
            with open_database() as db:
                migrate(db, tmp_path)
                bootstrap_owner(db, "edmotor", "EdMotor", password)
            with TestClient(app) as api:
                owner = _authorize(api.post(f"{AUTH}/login", json={
                    "username": "edmotor", "password": password,
                }), 200)
                customer = _authorize(api.post(f"{AUTH}/register", json={
                    "username": "perfil_cliente", "displayName": "Cliente Perfil", "password": password,
                }), 201)
                other = _authorize(api.post(f"{AUTH}/register", json={
                    "username": "perfil_otro", "displayName": "Otro Cliente", "password": password,
                }), 201)
                with open_database() as db:
                    assert PROFILE_MIGRATION in migrate(db)
                    assert migrate(db) == []
                yield api, owner, customer, other
        finally:
            admin.execute(sql.SQL("DROP SCHEMA {} CASCADE").format(schema))


def test_private_profile_metadata_for_existing_accounts(accounts):
    api, owner, customer, other = accounts
    for method, path, arguments in (
        ("GET", PROFILE, {}),
        ("PUT", PROFILE, {"json": {"phone": "3001234567"}}),
        ("GET", AVATAR, {}),
        ("PUT", AVATAR, {"content": b"photo", "headers": {"Content-Type": "image/jpeg"}}),
        ("DELETE", AVATAR, {}),
    ):
        anonymous = api.request(method, path, **arguments)
        assert anonymous.status_code == 401
        assert anonymous.headers["cache-control"] == "no-store"

    for headers in (owner, customer, other):
        assert api.get(PROFILE, headers=headers).json() == EMPTY_PROFILE

    payload = {"phone": " (300) 123-4567 ", "birthDate": "1996-02-29"}
    saved = api.put(PROFILE, headers=customer, json=payload)
    assert saved.status_code == 200
    assert saved.headers["cache-control"] == "no-store"
    profile = {"phone": "3001234567", "birthDate": "1996-02-29", "avatarVersion": None}
    assert saved.json() == api.get(PROFILE, headers=customer).json() == profile

    owner_saved = api.put(PROFILE, headers=owner, json={"phone": "+57 311 234 5678", "birthDate": None})
    assert owner_saved.status_code == 200
    assert owner_saved.json() == {**EMPTY_PROFILE, "phone": "+573112345678"}
    assert api.get(PROFILE, headers=customer).json() == profile
    assert api.get(PROFILE, headers=other).json() == EMPTY_PROFILE

    public_user = api.get(f"{AUTH}/me", headers=customer).json()
    assert set(public_user) == {"id", "username", "displayName", "role"}
    attempted = api.put(PROFILE, headers=other, json={**payload, "userId": public_user["id"]})
    assert attempted.status_code == 422
    assert api.get(PROFILE, headers=other, params={"userId": public_user["id"]}).json() == EMPTY_PROFILE
    assert api.get(PROFILE, headers=customer).json() == profile
    assert api.put(PROFILE, headers=customer, json={}).json() == EMPTY_PROFILE


def test_invalid_profile_fields_leave_saved_data_unchanged(accounts):
    api, _, customer, _ = accounts
    payload = {"phone": "3015551234", "birthDate": "1996-02-29"}
    expected = api.put(PROFILE, headers=customer, json=payload).json()
    tomorrow = (datetime.now(BOGOTA).date() + timedelta(days=1)).isoformat()
    for key, value in (
        ("phone", "not a phone"),
        ("phone", "+0000000000"),
        ("phone", "1234567890"),
        ("birthDate", "1997-02-29"),
        ("birthDate", "19960229"),
        ("birthDate", tomorrow),
    ):
        rejected = api.put(PROFILE, headers=customer, json={**payload, key: value})
        assert rejected.status_code == 422
        assert rejected.headers["cache-control"] == "no-store"
        assert value not in rejected.text
        assert api.get(PROFILE, headers=customer).json() == expected


def test_avatar_is_private_and_photo_operations_preserve_profile_fields(accounts):
    api, owner, customer, other = accounts
    content = {"Content-Type": "image/jpeg"}
    original = {"phone": "3125551234", "birthDate": "2000-03-26"}
    assert api.put(PROFILE, headers=customer, json=original).status_code == 200
    with Image.new("RGB", (800, 400), "seagreen") as image, BytesIO() as source:
        metadata = Image.Exif()
        metadata[274] = 6  # Record rotation through EXIF, not the JPEG pixels.
        metadata[270] = "Comentario privado original"
        image.save(source, format="JPEG", exif=metadata, comment=b"Comentario privado JPEG")
        jpeg = source.getvalue()

    upload = api.put(AVATAR, headers={**customer, **content}, content=jpeg)
    assert upload.status_code == 200
    version = upload.json()["avatarVersion"]
    assert UUID(version)
    assert upload.json() == {**original, "avatarVersion": version}
    assert api.get(PROFILE, headers=customer).json() == upload.json()
    downloaded = api.get(AVATAR, headers=customer)
    assert downloaded.status_code == 200
    assert downloaded.headers["content-type"] == "image/jpeg"
    assert downloaded.headers["cache-control"] == "no-store"
    assert downloaded.headers["x-content-type-options"] == "nosniff"
    with Image.open(BytesIO(downloaded.content)) as published:
        assert published.size == (256, 512)
        assert not published.getexif()
        assert "comment" not in published.info

    for headers in (owner, other):
        assert api.get(AVATAR, headers=headers).status_code == 404
        assert api.delete(AVATAR, headers=headers).json() == EMPTY_PROFILE
    assert api.put(AVATAR, headers={**customer, **content}, content=b"invalid jpeg").status_code == 415
    assert api.put(AVATAR, headers={**customer, **content}, content=b"a" * (MAX_AVATAR_BYTES + 1)).status_code == 413
    assert api.put(AVATAR, headers={**customer, "Content-Type": "text/plain"}, content=jpeg).status_code == 415
    assert api.get(AVATAR, headers=customer).content == downloaded.content

    revised = {"phone": "+573135551234", "birthDate": None}
    assert api.put(PROFILE, headers=customer, json=revised).json() == {**revised, "avatarVersion": version}
    owner_photo = api.put(AVATAR, headers={**owner, **content}, content=jpeg)
    assert owner_photo.status_code == 200
    assert owner_photo.json()["avatarVersion"] != version
    assert api.delete(AVATAR, headers=customer).json() == {**revised, "avatarVersion": None}
    assert api.delete(AVATAR, headers=customer).json() == {**revised, "avatarVersion": None}
    assert api.get(AVATAR, headers=customer).status_code == 404
    assert api.get(AVATAR, headers=owner).content == downloaded.content
