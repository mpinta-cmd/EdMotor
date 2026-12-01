import os
import secrets
from concurrent.futures import ThreadPoolExecutor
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


def test_preventive_baselines_are_scoped_and_preserve_workshop_history(garage):
    http, owner = garage
    client = _register(http, "cliente_preventivo")
    other = _register(http, "otro_preventivo")
    vehicle = _vehicle(http, client)
    vehicle_path = f"{PREFIX}/vehicles/{vehicle['id']}"
    catalogue_path = f"{PREFIX}/maintenance/baselines"
    oil_path = f"{vehicle_path}/maintenance-baselines/OIL"
    belt_path = f"{vehicle_path}/maintenance-baselines/TIMING_BELT"

    workshop_response = http.post(f"{vehicle_path}/maintenance", headers=owner, json={
        "requestId": str(uuid4()), "serviceType": "Cambio de aceite", "summary": "Servicio firmado por el taller",
        "mileageKm": 122_000, "nextOilChangeKm": 129_000,
    })
    assert workshop_response.status_code == 201
    workshop_report = workshop_response.json()

    oil = {"currentMileageKm": 125_000, "lastMileageKm": 122_500, "nextMileageKm": 130_000}
    belt = {"currentMileageKm": 126_000, "lastMileageKm": 99_500, "nextMileageKm": 150_000}
    saved_plans = []
    for path, service, body in ((oil_path, "OIL", oil), (belt_path, "TIMING_BELT", belt)):
        response = http.put(path, headers=client, json=body)
        assert response.status_code == 200
        result = response.json()
        assert result["vehicle"]["odometerKm"] == body["currentMileageKm"]
        assert result["baseline"] == {
            "vehicleId": vehicle["id"], "service": service, "lastMileageKm": body["lastMileageKm"],
            "nextMileageKm": body["nextMileageKm"], "updatedAtMillis": result["vehicle"]["odometerUpdatedAtMillis"],
        }
        assert result["baseline"]["updatedAtMillis"] > 0
        saved_plans.append(result["baseline"])

    corrected = http.put(
        oil_path, headers=client, json={**oil, "currentMileageKm": 125_500, "nextMileageKm": 131_000},
    )
    assert corrected.status_code == 200
    saved_vehicle = corrected.json()["vehicle"]
    saved_plans[0] = corrected.json()["baseline"]
    assert saved_vehicle["odometerKm"] == 125_500
    assert saved_plans[0]["nextMileageKm"] == 131_000

    for headers, status in (({}, 401), (owner, 403), (other, 404)):
        assert http.put(oil_path, headers=headers, json=oil).status_code == status
    for invalid in (
        {**oil, "currentMileageKm": 122_000},
        {**oil, "currentMileageKm": 140_000, "nextMileageKm": oil["lastMileageKm"]},
    ):
        assert http.put(oil_path, headers=client, json=invalid).status_code == 422
    assert http.get(catalogue_path).status_code == 401
    assert http.get(catalogue_path, headers=client).json() == saved_plans
    assert http.get(catalogue_path, headers=owner).json() == saved_plans
    assert http.get(catalogue_path, headers=other).json() == []
    assert http.get(f"{PREFIX}/vehicles", headers=client).json() == [saved_vehicle]
    assert http.get(f"{PREFIX}/maintenance", headers=client).json() == [workshop_report]
    assert http.get(f"{PREFIX}/maintenance", headers=other).json() == []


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
    assert legacy.json()["parts"] == [] and legacy.json()["totalCostCop"] == 0
    assert legacy.json()["deductInventory"] is False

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


def _catalog_product(http, owner, name, stock, *, promotion=None):
    response = http.post(f"{PREFIX}/products", headers=owner, json={
        "name": name, "description": "Repuesto para mantenimiento", "category": "Taller",
        "priceCop": 20_000, "promotionPriceCop": promotion, "stock": stock,
    })
    assert response.status_code == 201
    return response.json()


def _catalog(http):
    return {product["id"]: product for product in http.get(f"{PREFIX}/products").json()}


def test_direct_reports_snapshot_costs_and_optionally_deduct_only_catalogue_stock(garage):
    http, owner = garage
    client = _register(http, "cliente_repuestos")
    vehicle = _vehicle(http, client)
    oil = _catalog_product(http, owner, "Aceite sintético", 3, promotion=16_000)
    path = f"{PREFIX}/vehicles/{vehicle['id']}/maintenance"
    body = {
        "requestId": str(uuid4()), "serviceType": "Cambio de aceite", "summary": "Aceite y filtro",
        "laborCostCop": 35_000, "parts": [
            {"productId": oil["id"], "quantity": 2},
            {"name": "Filtro aportado por el cliente", "quantity": 1, "unitPriceCop": 10_000},
        ],
    }
    assert http.post(path, headers=client, json=body).status_code == 403
    response = http.post(path, headers=owner, json=body)
    assert response.status_code == 201
    no_debit = response.json()
    assert not no_debit["deductInventory"]
    assert no_debit["partsCostCop"] == 42_000 and no_debit["totalCostCop"] == 77_000
    assert _catalog(http)[oil["id"]]["stock"] == 3
    assert _catalog(http)[oil["id"]]["version"] == oil["version"]

    debit = {**body, "requestId": str(uuid4()), "deductInventory": True}
    response = http.post(path, headers=owner, json=debit)
    assert response.status_code == 201
    report = response.json()
    assert report["deductInventory"] and report["laborCostCop"] == 35_000
    assert report["parts"] == [
        {"productId": oil["id"], "name": "Aceite sintético", "quantity": 2, "unitPriceCop": 16_000},
        {"productId": None, "name": "Filtro aportado por el cliente", "quantity": 1, "unitPriceCop": 10_000},
    ]
    current = _catalog(http)[oil["id"]]
    assert current["stock"] == 1 and current["version"] == oil["version"] + 1
    assert http.put(f"{PREFIX}/products/{oil['id']}", headers=owner, json={
        "name": "Otro aceite", "description": oil["description"], "category": oil["category"],
        "priceCop": 25_000, "stock": 0, "version": current["version"],
    }).status_code == 200
    assert http.post(path, headers=owner, json=debit).json() == report
    assert http.post(path, headers=owner, json={**debit, "laborCostCop": 1}).status_code == 409
    assert _catalog(http)[oil["id"]]["stock"] == 0
    assert http.get(f"{PREFIX}/maintenance", headers=client).json() == [report, no_debit]


def test_appointment_billing_failure_rolls_back_and_concurrent_retries_debit_once(garage):
    http, owner = garage
    client = _register(http, "cliente_stock")
    vehicle = _vehicle(http, client)
    oil = _catalog_product(http, owner, "Aceite lubricante", 2)
    filter_product = _catalog_product(http, owner, "Filtro de aceite", 1)
    appointment = _completed_appointment(vehicle, "Cambio de aceite")
    path = f"{PREFIX}/appointments/{appointment}/maintenance"
    valid = {"summary": "Cambio completo", "mileageKm": 60_000, "deductInventory": True, "parts": [
        {"productId": oil["id"], "quantity": 2},
        {"productId": filter_product["id"], "quantity": 1, "unitPriceCop": 0},
    ]}
    for invalid_parts in ([], [valid["parts"][0], valid["parts"][0]], [{"quantity": 1}]):
        assert http.post(path, headers=owner, json={**valid, "parts": invalid_parts}).status_code == 422
    assert http.post(path, headers=owner, json={**valid, "laborCostCop": 2**63 - 1}).status_code == 422
    invalid_stock = {**valid, "parts": [valid["parts"][0], {"productId": filter_product["id"], "quantity": 2}]}
    assert http.post(path, headers=owner, json=invalid_stock).status_code == 409
    assert _catalog(http)[oil["id"]]["stock"] == 2
    assert _catalog(http)[oil["id"]]["version"] == oil["version"]
    assert http.get(f"{PREFIX}/maintenance", headers=client).json() == []
    assert http.get(f"{PREFIX}/vehicles", headers=client).json()[0]["odometerKm"] is None

    with ThreadPoolExecutor(max_workers=2) as pool:
        attempts = [pool.submit(http.post, path, headers=owner, json=valid) for _ in range(2)]
        first, second = [attempt.result(timeout=20) for attempt in attempts]
    assert first.status_code == second.status_code == 201
    assert first.json() == second.json()
    assert first.json()["totalCostCop"] == 40_000
    inventory = _catalog(http)
    for product in (oil, filter_product):
        assert inventory[product["id"]]["stock"] == 0
        assert inventory[product["id"]]["version"] == product["version"] + 1
    assert http.get(f"{PREFIX}/maintenance", headers=client).json() == [first.json()]
    assert http.get(f"{PREFIX}/vehicles", headers=client).json()[0]["odometerKm"] == 60_000


def test_report_and_checkout_compete_for_the_same_stock(garage):
    http, owner = garage
    client = _register(http, "cliente_compra_stock")
    vehicle = _vehicle(http, client)
    filter_product = _catalog_product(http, owner, "Último filtro", 1)
    part = {"productId": filter_product["id"], "quantity": 1}
    report = {
        "requestId": str(uuid4()), "serviceType": "Cambio de aceite", "summary": "Cambio de filtro",
        "deductInventory": True, "parts": [part],
    }
    order = {"requestId": str(uuid4()), "items": [part], "expectedTotalCop": filter_product["priceCop"]}

    with ThreadPoolExecutor(max_workers=2) as pool:
        maintenance = pool.submit(http.post, f"{PREFIX}/vehicles/{vehicle['id']}/maintenance", headers=owner, json=report)
        checkout = pool.submit(http.post, f"{PREFIX}/orders/checkout", headers=client, json=order)
        results = [maintenance.result(timeout=20), checkout.result(timeout=20)]
    assert sorted(response.status_code for response in results) == [201, 409]
    current = _catalog(http)[filter_product["id"]]
    assert current["stock"] == 0 and current["version"] == filter_product["version"] + 1
    expected_reports = 1 if results[0].status_code == 201 else 0
    assert len(http.get(f"{PREFIX}/maintenance", headers=client).json()) == expected_reports
