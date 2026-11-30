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

AUTH = "/api/v1/auth"
ORDERS = "/api/v1/orders"
VEHICLES = "/api/v1/vehicles"
APPOINTMENTS = "/api/v1/appointments"
PRODUCTS = "/api/v1/products"
UNIT_PRICE = 50_000


def _authorize(response, expected_status):
    assert response.status_code == expected_status, response.text
    return {"Authorization": f"Bearer {response.json()['token']}"}


def _product(db, name, stock):
    return db.execute(
        """INSERT INTO products (name, description, category, price_cop, stock, is_active)
           VALUES (%s, 'Ficha QA', 'Filtros', %s, %s, true) RETURNING id""",
        (name, UNIT_PRICE, stock),
    ).fetchone()["id"]


@pytest.fixture
def env(monkeypatch: pytest.MonkeyPatch):
    dsn = os.environ.get("EDMOTOR_TEST_DATABASE_URL")
    if not dsn:
        pytest.skip("Define EDMOTOR_TEST_DATABASE_URL para un PostgreSQL de prueba.")
    if conninfo_to_dict(dsn).get("host") not in {"127.0.0.1", "localhost", "::1"}:
        raise ValueError("Estas pruebas requieren un PostgreSQL desechable local.")
    from edmotor.main import app

    schema_name = f"edmotor_client_{secrets.token_hex(8)}"
    schema = sql.Identifier(schema_name)
    with psycopg.connect(dsn, autocommit=True) as admin:
        admin.execute(sql.SQL("CREATE SCHEMA {}").format(schema))
        try:
            monkeypatch.setenv("EDMOTOR_DATABASE_URL", make_conninfo(dsn, options=f"-csearch_path={schema_name}"))
            password = secrets.token_urlsafe(24)
            with open_database() as db:
                migrate(db)
                bootstrap_owner(db, "edmotor", "EdMotor", password)
                product_id = _product(db, "Filtro de aceite QA", 10)
            with TestClient(app) as api:
                owner = _authorize(api.post(f"{AUTH}/login", json={"username": "edmotor", "password": password}), 200)
                ana = _authorize(api.post(f"{AUTH}/register", json={
                    "username": "cliente_ana", "displayName": "Ana QA", "password": password,
                }), 201)
                beto = _authorize(api.post(f"{AUTH}/register", json={
                    "username": "cliente_beto", "displayName": "Beto QA", "password": password,
                }), 201)
                yield api, owner, ana, beto, product_id
        finally:
            admin.execute(sql.SQL("DROP SCHEMA {} CASCADE").format(schema))


def _checkout(api, headers, product_id, quantity):
    return api.post(f"{ORDERS}/checkout", headers=headers, json={
        "requestId": str(uuid4()),
        "items": [{"productId": product_id, "quantity": quantity}],
        "expectedTotalCop": quantity * UNIT_PRICE,
    })


def _stock(api, product_id):
    return next(item["stock"] for item in api.get(PRODUCTS).json() if item["id"] == product_id)


def test_client_cancels_own_pickup_order_and_restores_stock(env):
    api, owner, ana, beto, product_id = env
    created = _checkout(api, ana, product_id, 3)
    assert created.status_code == 201, created.text
    order_id = created.json()["id"]
    assert _stock(api, product_id) == 7

    assert api.post(f"{ORDERS}/{order_id}/cancel", headers=beto).status_code == 404
    assert api.post(f"{ORDERS}/{order_id}/cancel", headers=owner).status_code == 403
    assert _stock(api, product_id) == 7

    cancelled = api.post(f"{ORDERS}/{order_id}/cancel", headers=ana)
    assert cancelled.status_code == 200, cancelled.text
    assert cancelled.json()["status"] == "REJECTED"
    assert _stock(api, product_id) == 10

    repeated = api.post(f"{ORDERS}/{order_id}/cancel", headers=ana)
    assert repeated.status_code == 200
    assert _stock(api, product_id) == 10, "repetir la cancelación no debe devolver stock dos veces"


def test_client_cannot_cancel_after_owner_confirms(env):
    api, owner, ana, _beto, product_id = env
    order_id = _checkout(api, ana, product_id, 1).json()["id"]
    confirmed = api.post(f"{ORDERS}/{order_id}/decision", headers=owner, json={"status": "CONFIRMED"})
    assert confirmed.status_code == 200, confirmed.text

    blocked = api.post(f"{ORDERS}/{order_id}/cancel", headers=ana)
    assert blocked.status_code == 409
    assert _stock(api, product_id) == 9


def test_client_deletes_only_vehicles_without_history(env):
    api, _owner, ana, beto, _product_id = env
    vehicle = api.post(VEHICLES, headers=ana, json={"brand": "Mazda", "model": "2", "year": 2015, "plate": "QAMZ15"})
    assert vehicle.status_code == 201, vehicle.text
    vehicle_id = vehicle.json()["id"]

    assert api.delete(f"{VEHICLES}/{vehicle_id}", headers=beto).status_code == 404

    scheduled = (datetime.now(UTC) + timedelta(days=2)).replace(hour=14, minute=0, second=0, microsecond=0)
    appointment = api.post(APPOINTMENTS, headers=ana, json={
        "requestId": str(uuid4()),
        "vehicleId": vehicle_id,
        "serviceType": "Diagnóstico",
        "scheduledAtMillis": int(scheduled.timestamp()) * 1000,
    })
    assert appointment.status_code == 201, appointment.text
    assert api.delete(f"{VEHICLES}/{vehicle_id}", headers=ana).status_code == 409

    cancelled = api.delete(
        f"{APPOINTMENTS}/{appointment.json()['id']}",
        headers=ana,
        params={"version": appointment.json()["version"]},
    )
    assert cancelled.status_code == 204, cancelled.text
    assert api.delete(f"{VEHICLES}/{vehicle_id}", headers=ana).status_code == 204
    assert all(item["id"] != vehicle_id for item in api.get(VEHICLES, headers=ana).json())

    fresh = api.post(VEHICLES, headers=ana, json={"brand": "Kia", "model": "Rio", "year": 2019, "plate": "QAKI19"})
    assert api.delete(f"{VEHICLES}/{fresh.json()['id']}", headers=ana).status_code == 204
