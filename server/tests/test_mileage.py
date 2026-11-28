import os
import secrets
from datetime import UTC, datetime, timedelta
from uuid import uuid4

import psycopg
import pytest
from fastapi.testclient import TestClient
from psycopg import sql
from psycopg.conninfo import conninfo_to_dict, make_conninfo

from edmotor.auth import bootstrap_owner
from edmotor.db import migrate, open_database


PREFIX = "/api/v1"


@pytest.fixture
def garage(monkeypatch):
    test_dsn = os.environ.get("EDMOTOR_TEST_DATABASE_URL")
    if not test_dsn:
        pytest.skip("Define EDMOTOR_TEST_DATABASE_URL para un PostgreSQL de prueba.")
    if conninfo_to_dict(test_dsn).get("host") not in {"127.0.0.1", "localhost", "::1"}:
        raise ValueError("Estas pruebas requieren un PostgreSQL desechable local.")
    from edmotor.main import app

    schema = f"edmotor_test_{secrets.token_hex(8)}"
    with psycopg.connect(test_dsn, autocommit=True) as administrator:
        administrator.execute(sql.SQL("CREATE SCHEMA {}").format(sql.Identifier(schema)))
        try:
            monkeypatch.setenv("EDMOTOR_DATABASE_URL", make_conninfo(test_dsn, options=f"-csearch_path={schema}"))
            owner_password = secrets.token_urlsafe(24)
            with open_database() as db:
                assert "006_vehicle_odometer.sql" in migrate(db)
                assert migrate(db) == []
                bootstrap_owner(db, "edmotor", "EdMotor", owner_password)
            with TestClient(app) as http:
                owner_response = http.post(f"{PREFIX}/auth/login", json={
                    "username": "edmotor", "password": owner_password,
                })
                assert owner_response.status_code == 200
                yield http, {"Authorization": f"Bearer {owner_response.json()['token']}"}
        finally:
            administrator.execute(sql.SQL("DROP SCHEMA {} CASCADE").format(sql.Identifier(schema)))


def _register(http, username):
    response = http.post(f"{PREFIX}/auth/register", json={
        "username": username, "displayName": "Cliente de prueba", "password": secrets.token_urlsafe(24),
    })
    assert response.status_code == 201
    return {"Authorization": f"Bearer {response.json()['token']}"}


def _vehicle(http, headers):
    response = http.post(f"{PREFIX}/vehicles", headers=headers, json={
        "brand": "Toyota", "model": "Corolla de prueba", "year": 2019, "plate": "QAKM19",
    })
    assert response.status_code == 201
    return response.json()


def _completed_appointment(vehicle, service_type):
    now = datetime.now(UTC)
    scheduled = now - timedelta(days=1)
    finished = scheduled + timedelta(hours=1)
    with open_database() as db:
        return db.execute(
            """
            INSERT INTO appointments(vehicle_id, client_id, service_type, scheduled_at, status,
                                     created_at, updated_at, finished_at)
            VALUES (%s, %s, %s, %s, 'COMPLETED', %s, %s, %s)
            RETURNING id
            """,
            (vehicle["id"], vehicle["clientId"], service_type, scheduled, scheduled - timedelta(days=1), finished, finished),
        ).fetchone()["id"]


def test_confirmed_odometer_is_scoped_and_can_be_corrected(garage):
    http, owner = garage
    client = _register(http, "cliente_km")
    other = _register(http, "otro_cliente")
    vehicle = _vehicle(http, client)
    assert vehicle["odometerKm"] is None and vehicle["odometerUpdatedAtMillis"] is None
    path = f"{PREFIX}/vehicles/{vehicle['id']}/odometer"
    payload = {"odometerKm": 120_100}

    for headers, status in (({}, 401), (owner, 403), (other, 404)):
        assert http.patch(path, headers=headers, json=payload).status_code == status
    for value in (-1, 2**31, "120100"):
        assert http.patch(path, headers=client, json={"odometerKm": value}).status_code == 422

    saved = http.patch(path, headers=client, json=payload)
    assert saved.status_code == 200
    assert saved.json()["odometerKm"] == 120_100
    assert saved.json()["odometerUpdatedAtMillis"] > 0
    corrected = http.patch(path, headers=client, json={"odometerKm": 120_000})
    assert corrected.status_code == 200
    assert corrected.json()["odometerKm"] == 120_000
    assert http.get(f"{PREFIX}/vehicles", headers=client).json() == [corrected.json()]
    assert http.get(f"{PREFIX}/vehicles", headers=owner).json() == [corrected.json()]
    assert http.get(f"{PREFIX}/vehicles", headers=other).json() == []


def test_reports_preserve_thresholds_without_lowering_confirmed_odometer(garage):
    http, owner = garage
    client = _register(http, "cliente_servicio")
    other = _register(http, "otro_cliente")
    vehicle = _vehicle(http, client)
    odometer_path = f"{PREFIX}/vehicles/{vehicle['id']}/odometer"
    initial = http.patch(odometer_path, headers=client, json={"odometerKm": 121_000}).json()
    oil_appointment = _completed_appointment(vehicle, "Cambio de aceite")
    oil_path = f"{PREFIX}/appointments/{oil_appointment}/maintenance"
    oil = {"summary": "Cambio de aceite registrado", "mileageKm": 120_000, "nextOilChangeKm": 125_000}

    assert http.post(oil_path, headers=client, json=oil).status_code == 403
    assert http.post(oil_path, headers=owner, json={**oil, "mileageKm": None}).status_code == 422
    assert http.post(oil_path, headers=owner, json={**oil, "nextOilChangeKm": 120_000}).status_code == 422
    first = http.post(oil_path, headers=owner, json=oil)
    assert first.status_code == 201
    assert first.json()["nextOilChangeKm"] == 125_000
    assert first.json()["nextTimingBeltChangeKm"] is None
    assert http.post(oil_path, headers=owner, json=oil).json() == first.json()
    assert http.post(oil_path, headers=owner, json={**oil, "nextOilChangeKm": 126_000}).status_code == 409
    assert http.get(f"{PREFIX}/vehicles", headers=client).json() == [initial]

    belt_appointment = _completed_appointment(vehicle, "Cambio de correa de distribución")
    belt = http.post(f"{PREFIX}/appointments/{belt_appointment}/maintenance", headers=owner, json={
        "summary": "Cambio de correa registrado", "mileageKm": 122_000, "nextTimingBeltChangeKm": 180_000,
    })
    assert belt.status_code == 201
    assert belt.json()["nextTimingBeltChangeKm"] == 180_000
    assert http.get(f"{PREFIX}/vehicles", headers=client).json()[0]["odometerKm"] == 122_000

    legacy_appointment = _completed_appointment(vehicle, "Revisión general")
    legacy = http.post(f"{PREFIX}/appointments/{legacy_appointment}/maintenance", headers=owner, json={
        "summary": "Revisión sin recordatorio",
    })
    assert legacy.status_code == 201
    assert legacy.json()["mileageKm"] is None and legacy.json()["nextOilChangeKm"] is None

    corrected = http.patch(odometer_path, headers=client, json={"odometerKm": 121_900})
    assert corrected.status_code == 200
    reports = http.get(f"{PREFIX}/maintenance", headers=client).json()
    assert reports == [legacy.json(), belt.json(), first.json()]
    assert http.get(f"{PREFIX}/maintenance", headers=other).json() == []


def test_workshop_can_record_a_direct_visit_for_an_existing_vehicle(garage):
    http, owner = garage
    client = _register(http, "cliente_visita")
    other = _register(http, "otro_taller")
    vehicle = _vehicle(http, client)
    other_vehicle = _vehicle(http, other)
    path = f"{PREFIX}/vehicles/{vehicle['id']}/maintenance"
    payload = {
        "requestId": str(uuid4()),
        "serviceType": "Cambio de aceite",
        "summary": "Cambio de aceite en una visita directa",
        "mileageKm": 120_000,
        "nextOilChangeKm": 125_000,
    }

    assert http.post(path, json=payload).status_code == 401
    assert http.post(path, headers=client, json=payload).status_code == 403
    assert http.post(path, headers=other, json=payload).status_code == 403
    assert http.post(f"{PREFIX}/vehicles/99999/maintenance", headers=owner, json=payload).status_code == 404
    assert http.post(path, headers=owner, json={**payload, "nextOilChangeKm": 120_000}).status_code == 422
    assert http.post(path, headers=owner, json={**payload, "serviceType": "Inválido"}).status_code == 422
    assert http.get(f"{PREFIX}/appointments", headers=client).json() == []

    response = http.post(path, headers=owner, json=payload)
    assert response.status_code == 201
    report = response.json()
    assert report["appointmentId"] is None
    assert report["vehicleId"] == vehicle["id"]
    assert report["serviceType"] == payload["serviceType"]
    assert report["performedAtMillis"] == report["createdAtMillis"] > 0
    assert report["nextOilChangeKm"] == 125_000
    assert http.post(path, headers=owner, json=payload).json() == report
    assert http.post(path, headers=owner, json={**payload, "summary": "Otro informe"}).status_code == 409
    wrong_vehicle = f"{PREFIX}/vehicles/{other_vehicle['id']}/maintenance"
    assert http.post(wrong_vehicle, headers=owner, json=payload).status_code == 409
    assert http.get(f"{PREFIX}/appointments", headers=client).json() == []
    assert http.get(f"{PREFIX}/maintenance", headers=client).json() == [report]
    assert http.get(f"{PREFIX}/maintenance", headers=owner).json() == [report]
    assert http.get(f"{PREFIX}/maintenance", headers=other).json() == []
    assert http.get(f"{PREFIX}/vehicles", headers=client).json()[0]["odometerKm"] == 120_000


def test_dated_direct_reports_alongside_appointment_history(garage):
    http, owner = garage
    client = _register(http, "cliente_historial")
    vehicle = _vehicle(http, client)
    odometer_path = f"{PREFIX}/vehicles/{vehicle['id']}/odometer"
    latest_reading = http.patch(odometer_path, headers=client, json={"odometerKm": 126_000}).json()
    appointment_id = _completed_appointment(vehicle, "Cambio de correa de distribución")
    appointment = http.post(
        f"{PREFIX}/appointments/{appointment_id}/maintenance",
        headers=owner,
        json={"summary": "Correa con cita", "mileageKm": 124_000, "nextTimingBeltChangeKm": 180_000},
    ).json()
    assert appointment["appointmentId"] == appointment_id
    assert appointment["serviceType"] == "Cambio de correa de distribución"
    assert appointment["performedAtMillis"] < appointment["createdAtMillis"]

    yesterday = int((datetime.now(UTC) - timedelta(days=1)).timestamp() * 1_000)
    direct_path = f"{PREFIX}/vehicles/{vehicle['id']}/maintenance"
    direct = {
        "requestId": str(uuid4()),
        "serviceType": "Cambio de aceite",
        "performedAtMillis": yesterday,
        "summary": "Aceite sin cita",
        "mileageKm": 123_000,
        "nextOilChangeKm": 128_000,
    }
    future = yesterday + 2 * 86_400_000
    assert http.post(direct_path, headers=owner, json={**direct, "performedAtMillis": future}).status_code == 422
    saved = http.post(direct_path, headers=owner, json=direct)
    assert saved.status_code == 201
    report = saved.json()
    assert report["performedAtMillis"] == yesterday
    assert http.post(direct_path, headers=owner, json=direct).json() == report
    assert http.post(direct_path, headers=owner, json={**direct, "performedAtMillis": yesterday - 1}).status_code == 409
    without_date = {key: value for key, value in direct.items() if key != "performedAtMillis"}
    assert http.post(direct_path, headers=owner, json=without_date).status_code == 409
    assert http.get(f"{PREFIX}/maintenance", headers=client).json() == [report, appointment]
    assert http.get(f"{PREFIX}/vehicles", headers=client).json() == [latest_reading]
