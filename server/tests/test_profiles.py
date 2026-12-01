import hashlib
import json
import os
import secrets
from datetime import UTC, datetime, timedelta
from io import BytesIO
from pathlib import Path
from uuid import UUID, uuid4

import psycopg
import pytest
from fastapi.testclient import TestClient
from PIL import Image
from psycopg import sql
from psycopg.conninfo import conninfo_to_dict, make_conninfo

from edmotor.auth import bootstrap_owner
from edmotor.db import SQL_DIRECTORY, migrate, open_database
from edmotor.profiles import BOGOTA, MAX_AVATAR_BYTES
from edmotor import workshop_maps


AUTH = "/api/v1/auth"
PROFILE = "/api/v1/profile"
AVATAR = f"{PROFILE}/avatar"
COVER = f"{PROFILE}/cover"
APPOINTMENTS = "/api/v1/appointments"
WORKSHOP_PROFILE = "/api/v1/workshop-profile"
WORKSHOP_AVATAR = f"{WORKSHOP_PROFILE}/avatar"
WORKSHOP_COVER = f"{WORKSHOP_PROFILE}/cover"
WORKSHOP_MAP = f"{WORKSHOP_PROFILE}/map"
EMPTY_PROFILE = {"phone": None, "alternatePhone": None, "birthDate": None, "avatarVersion": None, "coverVersion": None}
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
    profile = {**EMPTY_PROFILE, "phone": "3001234567", "birthDate": "1996-02-29"}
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
    original = {"phone": "3125551234", "alternatePhone": "3175551234", "birthDate": "2000-03-26"}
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
    assert upload.json() == {**EMPTY_PROFILE, **original, "avatarVersion": version}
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
    updated = {**EMPTY_PROFILE, **revised, "alternatePhone": original["alternatePhone"]}
    assert api.put(PROFILE, headers=customer, json=revised).json() == {**updated, "avatarVersion": version}
    owner_photo = api.put(AVATAR, headers={**owner, **content}, content=jpeg)
    assert owner_photo.status_code == 200
    assert owner_photo.json()["avatarVersion"] != version
    assert api.delete(AVATAR, headers=customer).json() == {**updated, "avatarVersion": None}
    assert api.delete(AVATAR, headers=customer).json() == {**updated, "avatarVersion": None}
    assert api.get(AVATAR, headers=customer).status_code == 404
    assert api.get(AVATAR, headers=owner).content == downloaded.content


def test_profile_alternate_phone_is_validated_and_old_apps_keep_it(accounts):
    api, _, customer, other = accounts
    primary = "3015550144"
    alternate = "3155550198"
    saved = api.put(PROFILE, headers=customer, json={"phone": primary, "alternatePhone": f"+57 {alternate}"})
    assert saved.json() == {**EMPTY_PROFILE, "phone": primary, "alternatePhone": f"+57{alternate}"}
    assert api.get(PROFILE, headers=other).json() == EMPTY_PROFILE

    for payload in (
        {"phone": primary, "alternatePhone": f"+57 {primary}"},
        {"phone": primary, "alternatePhone": 3155550198},
        {"phone": alternate},
    ):
        assert api.put(PROFILE, headers=customer, json=payload).status_code == 422
        assert api.get(PROFILE, headers=customer).json() == saved.json()

    changed = api.put(PROFILE, headers=customer, json={"phone": "3025550144", "birthDate": "1996-02-29"})
    assert changed.json()["alternatePhone"] == f"+57{alternate}"
    removed = api.put(PROFILE, headers=customer, json={"phone": changed.json()["phone"], "alternatePhone": None})
    assert removed.json()["alternatePhone"] is None


def _booking_payload(api, customer):
    vehicle = api.post("/api/v1/vehicles", headers=customer, json={
        "brand": "Chevrolet", "model": "Aveo", "year": 2018, "plate": "QAAV18",
    })
    assert vehicle.status_code == 201
    scheduled = (datetime.now(UTC) + timedelta(days=2)).replace(hour=14, minute=0, second=0, microsecond=0)
    return {
        "requestId": str(uuid4()), "vehicleId": vehicle.json()["id"],
        "serviceType": "Revisión general", "scheduledAtMillis": int(scheduled.timestamp()) * 1000,
    }


def test_appointment_contact_phones_are_scoped_and_survive_changes(accounts):
    api, owner, customer, other = accounts
    assert api.get(APPOINTMENTS).status_code == 401
    payload = _booking_payload(api, customer)
    main_phone = "3005550144"
    alternate = "+16465550198"
    duplicate = {**payload, "contactPhone": main_phone, "alternateContactPhone": f"+57{main_phone}"}
    assert api.post(APPOINTMENTS, headers=customer, json=duplicate).status_code == 422
    fields = {"contactPhone": "(300) 555-0144", "alternateContactPhone": "+1 646 555 0198"}
    appointment = api.post(APPOINTMENTS, headers=customer, json={**payload, **fields})
    assert appointment.status_code == 201
    assert appointment.headers["cache-control"] == "no-store"
    expected = appointment.json()
    assert expected["contactPhone"] == main_phone
    assert expected["alternateContactPhone"] == alternate
    assert {"phone", "birthDate", "avatarVersion", "alternatePhone"}.isdisjoint(expected)
    assert api.get(PROFILE, headers=customer).json() == EMPTY_PROFILE
    assert api.get(APPOINTMENTS, headers=owner).json() == [expected]
    assert api.get(APPOINTMENTS, headers=customer).json() == [expected]
    assert api.get(APPOINTMENTS, headers=other).json() == []
    assert api.get(APPOINTMENTS, headers=owner).headers["cache-control"] == "no-store"

    path = f"{APPOINTMENTS}/{expected['id']}"
    assert api.patch(path, headers=other, json={
        "version": expected["version"], "action": "RESCHEDULE", "scheduledAtMillis": expected["scheduledAtMillis"],
    }).status_code == 404
    normalized = {**payload, "contactPhone": main_phone, "alternateContactPhone": alternate}
    assert api.post(APPOINTMENTS, headers=customer, json=normalized).json() == expected
    assert api.post(APPOINTMENTS, headers=customer, json={**normalized, "alternateContactPhone": None}).status_code == 409

    confirmed = api.patch(path, headers=owner, json={"version": expected["version"], "action": "CONFIRM"}).json()
    with open_database() as db:
        db.execute("UPDATE appointments SET scheduled_at = now() - interval '1 minute' WHERE id = %s", (expected["id"],))
    completed = api.patch(path, headers=owner, json={"version": confirmed["version"], "action": "FINISH"})
    assert completed.status_code == 200
    assert completed.json()["status"] == "COMPLETED"
    assert completed.json()["contactPhone"] == main_phone
    assert completed.json()["alternateContactPhone"] == alternate


def test_legacy_appointment_gets_profile_phones_and_explicit_omission_stays_private(accounts):
    api, owner, customer, other = accounts
    profile = {"phone": "3005550111", "alternatePhone": "3015550112", "birthDate": "1990-05-07"}
    for actor in (customer, other):
        assert api.put(PROFILE, headers=actor, json=profile).status_code == 200

    payload = _booking_payload(api, customer)
    legacy = api.post(APPOINTMENTS, headers=customer, json=payload).json()
    assert legacy["contactPhone"] == profile["phone"]
    assert legacy["alternateContactPhone"] == profile["alternatePhone"]
    assert api.post(APPOINTMENTS, headers=customer, json={**payload, "contactPhone": None}).status_code == 409
    empty = api.post(APPOINTMENTS, headers=other, json={
        **_booking_payload(api, other), "contactPhone": None, "alternateContactPhone": None,
    }).json()
    assert {"contactPhone": empty["contactPhone"], "alternateContactPhone": empty["alternateContactPhone"]} == {
        "contactPhone": None, "alternateContactPhone": None,
    }

    changed = {"phone": "3025550150", "alternatePhone": None}
    assert api.put(PROFILE, headers=customer, json=changed).status_code == 200
    assert api.put(PROFILE, headers=other, json=changed).status_code == 200
    listed = {entry["id"]: entry for entry in api.get(APPOINTMENTS, headers=owner).json()}
    assert listed[legacy["id"]]["contactPhone"] == changed["phone"]
    assert listed[legacy["id"]]["alternateContactPhone"] is None
    assert listed[empty["id"]]["contactPhone"] is None
    assert listed[empty["id"]]["alternateContactPhone"] is None


def test_owner_reads_the_correct_profile_and_avatar_only_through_an_existing_appointment(accounts):
    api, owner, customer, other = accounts
    assert api.put(PROFILE, headers=customer, json={
        "phone": "3005550144", "alternatePhone": "3155550198", "birthDate": "1996-02-29",
    }).status_code == 200
    with Image.new("RGB", (72, 48), "lightblue") as image, BytesIO() as source:
        image.save(source, format="JPEG")
        upload = api.put(AVATAR, headers={**customer, "Content-Type": "image/jpeg"}, content=source.getvalue())
    assert upload.status_code == 200

    booked = api.post(APPOINTMENTS, headers=customer, json={**_booking_payload(api, customer), "contactPhone": None})
    assert booked.status_code == 201
    appointment = booked.json()
    appointment_path = f"{APPOINTMENTS}/{appointment['id']}"
    path = f"{appointment_path}/customer-profile"
    avatar_path = f"{path}/avatar"

    for endpoint in (path, avatar_path):
        for headers, expected in (({}, 401), (customer, 403), (other, 403)):
            rejected = api.get(endpoint, headers=headers)
            assert rejected.status_code == expected
            assert rejected.headers["cache-control"] == "no-store"

    metadata = api.get(path, headers=owner)
    assert metadata.status_code == 200
    assert metadata.headers["cache-control"] == "no-store"
    assert metadata.json() == {
        "displayName": "Cliente Perfil",
        "avatarVersion": upload.json()["avatarVersion"],
    }
    avatar = api.get(avatar_path, headers=owner)
    assert avatar.status_code == 200
    assert avatar.headers["content-type"] == "image/jpeg"
    assert avatar.headers["cache-control"] == "no-store"
    assert avatar.headers["x-content-type-options"] == "nosniff"
    assert avatar.content == api.get(AVATAR, headers=customer).content

    other_booked = api.post(APPOINTMENTS, headers=other, json=_booking_payload(api, other))
    assert other_booked.status_code == 201
    other_appointment = other_booked.json()
    other_appointment_path = f"{APPOINTMENTS}/{other_appointment['id']}"
    other_path = f"{other_appointment_path}/customer-profile"
    assert api.get(other_path, headers=owner).json() == {
        "displayName": "Otro Cliente",
        "avatarVersion": None,
    }
    assert api.get(f"{other_path}/avatar", headers=owner).status_code == 404
    assert api.delete(other_appointment_path, headers=other, params={"version": other_appointment["version"]}).status_code == 204
    assert api.get(other_path, headers=owner).status_code == 404

    confirmed = api.patch(appointment_path, headers=owner, json={"version": appointment["version"], "action": "CONFIRM"})
    assert confirmed.status_code == 200
    with open_database() as db:
        db.execute("UPDATE appointments SET scheduled_at = now() - interval '1 minute' WHERE id = %s", (appointment["id"],))
    completed = api.patch(appointment_path, headers=owner, json={
        "version": confirmed.json()["version"], "action": "FINISH",
    })
    assert completed.status_code == 200
    assert api.get(path, headers=owner).json() == metadata.json()
    assert api.get(avatar_path, headers=owner).content == avatar.content


def test_workshop_profile_exposes_only_owner_configured_business_details(accounts):
    api, owner, customer, other = accounts
    private_details = {"phone": "3005550144", "alternatePhone": "3155550198", "birthDate": "1996-02-29"}
    assert api.put(PROFILE, headers=owner, json=private_details).status_code == 200

    for method, path, arguments in (
        ("GET", WORKSHOP_PROFILE, {}),
        ("PUT", WORKSHOP_PROFILE, {"json": {"phone": "+576015550198"}}),
        ("GET", WORKSHOP_AVATAR, {}),
    ):
        anonymous = api.request(method, path, **arguments)
        assert anonymous.status_code == 401
        assert anonymous.headers["cache-control"] == "no-store"

    initial = {
        "displayName": "EdMotor", "phone": None, "about": None, "address": None,
        "showAvatar": False, "avatarVersion": None, "coverVersion": None,
    }
    assert api.get(WORKSHOP_PROFILE, headers=customer).json() == initial
    public_details = {
        "phone": "+57 (601) 555-0198",
        "about": "  Mantenimiento y repuestos automotrices.  ",
        "address": "Calle de prueba 42, Bogotá",
        "showAvatar": False,
    }
    assert api.put(WORKSHOP_PROFILE, headers=customer, json=public_details).status_code == 403
    assert api.put(WORKSHOP_PROFILE, headers=other, json=public_details).status_code == 403
    saved = api.put(WORKSHOP_PROFILE, headers=owner, json=public_details)
    assert saved.status_code == 200
    assert saved.json() == {
        **initial, **public_details, "phone": "+576015550198", "about": "Mantenimiento y repuestos automotrices.",
    }
    for headers in (owner, customer, other):
        listing = api.get(WORKSHOP_PROFILE, headers=headers)
        assert listing.status_code == 200
        assert listing.headers["cache-control"] == "no-store"
        assert listing.json() == saved.json()
    assert api.put(WORKSHOP_PROFILE, headers=owner, json={**public_details, "phone": "invalid"}).status_code == 422
    assert api.put(WORKSHOP_PROFILE, headers=owner, json={**public_details, "address": "x" * 241}).status_code == 422
    assert api.put(WORKSHOP_PROFILE, headers=owner, json={**public_details, "about": "x" * 1201}).status_code == 422
    assert api.get(WORKSHOP_PROFILE, headers=customer).json() == saved.json()
    cleared = api.put(WORKSHOP_PROFILE, headers=owner, json={"phone": None, "about": "  ", "address": None})
    assert cleared.status_code == 200
    assert api.get(WORKSHOP_PROFILE, headers=customer).json() == cleared.json() == initial
    assert api.get(PROFILE, headers=owner).json() == {**EMPTY_PROFILE, **private_details}


def test_workshop_avatar_is_shared_only_by_owner_choice(accounts):
    api, owner, customer, other = accounts
    with Image.new("RGB", (72, 48), "lightblue") as image, BytesIO() as source:
        image.save(source, format="JPEG")
        jpeg = source.getvalue()
    assert api.put(AVATAR, headers={**customer, "Content-Type": "image/jpeg"}, content=jpeg).status_code == 200
    assert api.put(WORKSHOP_PROFILE, headers=owner, json={"showAvatar": True}).status_code == 200
    assert api.get(WORKSHOP_PROFILE, headers=customer).json()["avatarVersion"] is None
    assert api.get(WORKSHOP_AVATAR, headers=customer).status_code == 404
    assert api.put(WORKSHOP_PROFILE, headers=owner, json={"showAvatar": False}).status_code == 200

    upload = api.put(AVATAR, headers={**owner, "Content-Type": "image/jpeg"}, content=jpeg)
    assert upload.status_code == 200
    assert api.get(WORKSHOP_PROFILE, headers=customer).json()["avatarVersion"] is None
    assert api.get(WORKSHOP_AVATAR, headers=customer).status_code == 404
    assert api.put(WORKSHOP_PROFILE, headers=other, json={"showAvatar": True}).status_code == 403
    enabled = api.put(WORKSHOP_PROFILE, headers=owner, json={"showAvatar": True})
    assert enabled.status_code == 200
    assert enabled.json()["avatarVersion"] == upload.json()["avatarVersion"]
    assert api.get(WORKSHOP_PROFILE, headers=customer).json() == enabled.json()
    photo = api.get(WORKSHOP_AVATAR, headers=customer)
    assert photo.status_code == 200
    assert photo.headers["cache-control"] == "no-store"
    assert photo.headers["content-type"] == "image/jpeg"
    assert photo.headers["x-content-type-options"] == "nosniff"
    assert photo.content == api.get(AVATAR, headers=owner).content
    assert api.put(WORKSHOP_PROFILE, headers=owner, json={"showAvatar": False}).status_code == 200
    assert api.get(WORKSHOP_AVATAR, headers=customer).status_code == 404
    assert api.get(AVATAR, headers=owner).content == photo.content


def test_workshop_cover_is_the_owners_profile_cover_and_respects_photo_sharing(accounts):
    api, owner, customer, other = accounts
    content_type = {"Content-Type": "image/jpeg"}
    private_fields = {"phone": "3105550111", "alternatePhone": "3015550112", "birthDate": "1990-05-07"}
    assert api.put(PROFILE, headers=owner, json=private_fields).status_code == 200

    with Image.new("RGB", (1600, 640), "navy") as image, BytesIO() as source:
        metadata = Image.Exif()
        metadata[270] = "Metadata privada de prueba"
        image.save(source, format="JPEG", exif=metadata, comment=b"metadata privada")
        jpeg = source.getvalue()

    for method in ("GET", "PUT", "DELETE"):
        anonymous = api.request(method, COVER, headers=content_type, content=jpeg)
        assert anonymous.status_code == 401
        assert anonymous.headers["cache-control"] == "no-store"
        assert api.request(method, COVER, headers={**customer, **content_type}, content=jpeg).status_code == 403
    assert api.get(WORKSHOP_COVER).status_code == 401
    assert api.get(COVER, headers=owner).status_code == 404

    avatar = api.put(AVATAR, headers={**owner, **content_type}, content=jpeg).json()["avatarVersion"]
    saved = api.put(COVER, headers={**owner, **content_type}, content=jpeg)
    assert saved.status_code == 200
    cover = saved.json()["coverVersion"]
    assert UUID(cover)
    expected = {**private_fields, "avatarVersion": avatar, "coverVersion": cover}
    assert saved.json() == api.get(PROFILE, headers=owner).json() == expected
    assert api.get(PROFILE, headers=customer).json()["coverVersion"] is None
    assert api.get(WORKSHOP_PROFILE, headers=customer).json()["coverVersion"] is None
    assert api.get(WORKSHOP_COVER, headers=customer).status_code == 404

    owner_cover = api.get(COVER, headers=owner)
    assert owner_cover.status_code == 200
    assert owner_cover.headers["content-type"] == "image/jpeg"
    assert owner_cover.headers["cache-control"] == "no-store"
    assert owner_cover.headers["x-content-type-options"] == "nosniff"
    with Image.open(BytesIO(owner_cover.content)) as normalized:
        assert normalized.size == (1280, 512)
        assert not normalized.getexif()
        assert "comment" not in normalized.info

    enabled = api.put(WORKSHOP_PROFILE, headers=owner, json={"showAvatar": True})
    assert enabled.json()["coverVersion"] == cover
    shared = api.get(WORKSHOP_COVER, headers=other)
    assert shared.status_code == 200
    assert shared.headers["cache-control"] == "no-store"
    assert shared.content == owner_cover.content
    assert api.get(WORKSHOP_AVATAR, headers=other).content != shared.content

    assert api.put(COVER, headers={**owner, **content_type}, content=b"invalid jpeg").status_code == 415
    oversized = api.put(COVER, headers={**owner, **content_type}, content=b"x" * (MAX_AVATAR_BYTES + 1))
    assert oversized.status_code == 413
    assert api.get(PROFILE, headers=owner).json() == expected
    assert api.put(WORKSHOP_PROFILE, headers=owner, json={"showAvatar": False}).status_code == 200
    assert api.get(WORKSHOP_COVER, headers=other).status_code == 404
    assert api.get(COVER, headers=owner).content == owner_cover.content

    removed = {**expected, "coverVersion": None}
    assert api.delete(COVER, headers=owner).json() == removed
    assert api.delete(COVER, headers=owner).json() == removed
    assert api.get(COVER, headers=owner).status_code == 404
    assert api.get(AVATAR, headers=owner).status_code == 200


def test_workshop_map_uses_only_the_current_address_and_revalidates_tiles(accounts, monkeypatch):
    api, owner, customer, other = accounts
    assert api.get(WORKSHOP_MAP).status_code == 401
    assert api.get(WORKSHOP_MAP, headers=customer).status_code == 404
    address = "4.598077, -74.076047"
    assert api.put(WORKSHOP_PROFILE, headers=owner, json={"address": address}).status_code == 200

    with Image.new("RGB", (256, 256), "#3498db") as tile, BytesIO() as output:
        tile.save(output, format="PNG")
        png = output.getvalue()
    requests = []

    def provider(host, path, headers, limit):
        assert host == workshop_maps.TILE_HOST
        assert path.startswith("/17/") and path.endswith(".png")
        requests.append((path, headers))
        cache_headers = {"cache-control": "max-age=1800", "etag": '"mock"', "content-type": "image/png"}
        return (304, cache_headers, b"") if headers else (200, cache_headers, png)

    monkeypatch.setattr(workshop_maps, "_provider_get", provider)
    first = api.get(WORKSHOP_MAP, headers=customer)
    assert first.status_code == 200
    assert first.headers["content-type"] == "image/png"
    assert first.headers["cache-control"] == "no-store"
    assert first.headers["X-EdMotor-Map-Address"] == hashlib.sha256(address.encode()).hexdigest()
    assert first.headers["X-EdMotor-Map-Point"] == "4.5980770,-74.0760470"
    assert first.headers["X-EdMotor-Map-Accuracy"] == "exact"
    with Image.open(BytesIO(first.content)) as preview:
        assert preview.size == (640, 320)
        assert preview.getpixel((320, 160)) == (52, 152, 219)
    visible = {path for path, _ in requests}
    assert 1 <= len(visible) == len(requests) <= 6
    assert api.get(WORKSHOP_MAP, headers=other).content == first.content
    assert len(requests) == len(visible)

    with open_database() as db:
        db.execute("UPDATE workshop_map_cache SET preview_until = now() - interval '1 second'")
        db.execute("UPDATE workshop_map_tiles SET fresh_until = now() - interval '1 second'")
    assert api.get(WORKSHOP_MAP, headers=customer).content == first.content
    assert {path for path, _ in requests[len(visible):]} == visible
    assert all(headers == {"If-None-Match": '"mock"'} for _, headers in requests[len(visible):])

    assert api.put(WORKSHOP_PROFILE, headers=owner, json={"address": None}).status_code == 200
    assert api.get(WORKSHOP_MAP, headers=customer).status_code == 404
    assert len(requests) == 2 * len(visible)


def test_workshop_map_refuses_ambiguous_addresses_and_recognizes_exact_street_formats(accounts, monkeypatch):
    api, owner, customer, _ = accounts
    monkeypatch.setenv("EDMOTOR_PHOTON_GEOCODING", "1")
    address = "Cl. 68 A # 23-30, Bogotá D.C."
    assert api.put(WORKSHOP_PROFILE, headers=owner, json={"address": address}).status_code == 200
    requests = []
    candidate = {
        "properties": {"street": "Calle 68A", "housenumber": "23-30", "city": "Bogotá"},
        "geometry": {"type": "Point", "coordinates": [-74.07, 4.6]},
    }
    features = [
        {"properties": {"name": "Bogotá"}, "geometry": {"type": "Point", "coordinates": [-74.1, 4.8]}},
        candidate,
        {**candidate, "geometry": {"type": "Point", "coordinates": [-74.2, 4.9]}},
    ]

    def provider(host, path, headers, limit):
        assert host == workshop_maps.PHOTON_HOST and "layer=house" in path
        requests.append(path)
        return 200, {}, json.dumps({"features": features}).encode()

    monkeypatch.setattr(workshop_maps, "_provider_get", provider)
    assert api.get(WORKSHOP_MAP, headers=customer).status_code == 404
    assert api.get(WORKSHOP_MAP, headers=owner).status_code == 404
    assert len(requests) == 1
    del features[2]
    assert workshop_maps._locate(address) == workshop_maps.Location((4.6, -74.07))
    assert len(requests) == 2
    del features[1]
    assert workshop_maps._locate(address) is None

    def temporarily_unavailable(host, path, headers, limit):
        assert host == workshop_maps.TILE_HOST
        requests.append(path)
        raise workshop_maps.MapProviderUnavailable()

    monkeypatch.setattr(workshop_maps, "_provider_get", temporarily_unavailable)
    assert api.put(WORKSHOP_PROFILE, headers=owner, json={"address": "4.6,-74.07"}).status_code == 200
    unavailable = api.get(WORKSHOP_MAP, headers=customer)
    assert unavailable.status_code == 503
    assert unavailable.headers["retry-after"] == "60"
    failed_request_count = len(requests)
    assert api.get(WORKSHOP_MAP, headers=owner).status_code == 503
    assert len(requests) == failed_request_count


def test_workshop_map_shows_an_approximate_locality_and_ignores_unrelated_matches(accounts, monkeypatch):
    api, owner, customer, other = accounts
    monkeypatch.setenv("EDMOTOR_PHOTON_GEOCODING", "1")
    address = "Buesaco nariño"
    assert api.put(WORKSHOP_PROFILE, headers=owner, json={"address": address}).status_code == 200
    town = {
        "properties": {
            "type": "city", "osm_key": "place", "osm_value": "town", "name": "Buesaco",
            "county": "Juanambú", "state": "Nariño", "country": "Colombia",
        },
        "geometry": {"type": "Point", "coordinates": [-77.156619, 1.384101]},
    }

    def alternative(coordinates, **properties):
        return {
            "properties": {**town["properties"], **properties},
            "geometry": {"type": "Point", "coordinates": coordinates},
        }

    features = [
        alternative([-77.0679001, 1.6572237], type="district", osm_value="hamlet", county="Colón (Génova)"),
        alternative([-77.7, 1.3], state="Otro departamento"),
        alternative([-77.2, 1.2], osm_key="boundary", osm_value="administrative"),
        town,
    ]
    with Image.new("RGB", (256, 256), "#4a8856") as tile, BytesIO() as output:
        tile.save(output, format="PNG")
        png = output.getvalue()
    lookups, tiles = [], []

    def provider(host, path, headers, limit):
        if host == workshop_maps.PHOTON_HOST:
            assert "layer=city" in path
            lookups.append(path)
            return 200, {}, json.dumps({"features": features}).encode()
        assert host == workshop_maps.TILE_HOST and path.startswith("/14/")
        tiles.append(path)
        return 200, {"content-type": "image/png", "cache-control": "max-age=1800"}, png

    monkeypatch.setattr(workshop_maps, "_provider_get", provider)
    preview = api.get(WORKSHOP_MAP, headers=customer)
    assert preview.status_code == 200
    assert preview.headers["X-EdMotor-Map-Address"] == hashlib.sha256(address.encode()).hexdigest()
    assert preview.headers["X-EdMotor-Map-Point"] == "1.3841010,-77.1566190"
    assert preview.headers["X-EdMotor-Map-Accuracy"] == "approximate"
    with Image.open(BytesIO(preview.content)) as image:
        assert image.size == (640, 320)
        assert image.getpixel((320, 160)) == (74, 136, 86)
    tile_count = len(tiles)
    assert 1 <= tile_count <= 6

    cached = api.get(WORKSHOP_MAP, headers=other)
    assert cached.headers["X-EdMotor-Map-Accuracy"] == "approximate"
    assert cached.content == preview.content
    assert len(lookups) == 1 and len(tiles) == tile_count

    with open_database() as db:
        db.execute("UPDATE workshop_map_cache SET preview_until = now() - interval '1 second'")
    reconstituted = api.get(WORKSHOP_MAP, headers=customer)
    assert reconstituted.headers["X-EdMotor-Map-Accuracy"] == "approximate"
    assert reconstituted.content == preview.content
    assert len(lookups) == 1 and len(tiles) == tile_count

    ambiguous_address = "Buesaco, Nariño, Colombia"
    features.append(alternative([-77.3, 1.8]))
    assert api.put(WORKSHOP_PROFILE, headers=owner, json={"address": ambiguous_address}).status_code == 200
    assert api.get(WORKSHOP_MAP, headers=customer).status_code == 404
    assert api.get(WORKSHOP_MAP, headers=other).status_code == 404
    assert len(lookups) == 2 and len(tiles) == tile_count
