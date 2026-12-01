import os
import secrets
from datetime import UTC, date, datetime, time, timedelta
from uuid import uuid4

import psycopg
import pytest
from fastapi.testclient import TestClient
from psycopg import sql
from psycopg.conninfo import conninfo_to_dict, make_conninfo

from edmotor import owner_statistics
from edmotor.auth import bootstrap_owner
from edmotor.db import migrate, open_database


PREFIX = "/api/v1"
TODAY = date(2026, 11, 28)


class FixedDateTime(datetime):
    @classmethod
    def now(cls, tz=None):
        instant = datetime(2026, 11, 29, 2, tzinfo=UTC)
        return instant.astimezone(tz)


@pytest.fixture
def workshop(monkeypatch):
    dsn = os.environ.get("EDMOTOR_TEST_DATABASE_URL")
    if not dsn:
        pytest.skip("Define EDMOTOR_TEST_DATABASE_URL para un PostgreSQL de prueba.")
    if conninfo_to_dict(dsn).get("host") not in {"127.0.0.1", "localhost", "::1"}:
        raise ValueError("Estas pruebas requieren un PostgreSQL desechable local.")
    from edmotor.main import app

    schema = f"edmotor_test_{secrets.token_hex(8)}"
    monkeypatch.setattr(owner_statistics, "datetime", FixedDateTime)
    with psycopg.connect(dsn, autocommit=True) as admin:
        admin.execute(sql.SQL("CREATE SCHEMA {}").format(sql.Identifier(schema)))
        try:
            monkeypatch.setenv("EDMOTOR_DATABASE_URL", make_conninfo(dsn, options=f"-csearch_path={schema}"))
            password = secrets.token_urlsafe(24)
            with open_database() as db:
                migrate(db)
                bootstrap_owner(db, "edmotor", "EdMotor", password)
            with TestClient(app) as api:
                login = api.post(f"{PREFIX}/auth/login", json={"username": "edmotor", "password": password})
                signup = api.post(f"{PREFIX}/auth/register", json={
                    "username": "cliente_estadisticas", "displayName": "Cliente QA", "password": secrets.token_urlsafe(24),
                })
                assert login.status_code == 200 and signup.status_code == 201
                owner, customer = [
                    {"Authorization": f"Bearer {response.json()['token']}"} for response in (login, signup)
                ]
                yield api, owner, customer, signup.json()["user"]["id"], login.json()["user"]["id"]
        finally:
            admin.execute(sql.SQL("DROP SCHEMA {} CASCADE").format(sql.Identifier(schema)))


def _stats(api, headers, days):
    response = api.get(f"{PREFIX}/statistics", headers=headers, params={"days": days})
    assert response.status_code == 200
    assert response.headers["cache-control"] == "no-store"
    return response.json()


def _product(db, name, category, stock, *, active=True):
    return db.execute(
        """INSERT INTO products (name, description, category, price_cop, stock, is_active)
           VALUES (%s, 'Ficha QA', %s, 1000, %s, %s) RETURNING id""",
        (name, category, stock, active),
    ).fetchone()["id"]


def _order(db, users, day_offset, hour, items, *, status="COMPLETED", pickup=True):
    client_id, owner_id = users
    when = datetime.combine(TODAY + timedelta(days=day_offset), time(hour), owner_statistics.BUSINESS_TIMEZONE)
    total = sum(quantity * price for _, _, quantity, price in items)
    order_id = db.execute(
        """INSERT INTO orders (
               client_user_id, request_id, client_name, status, total_cop, created_at,
               reviewed_at, reviewed_by, payment_method
           ) VALUES (%s, %s, 'Cliente QA', %s, %s, %s, %s, %s, %s) RETURNING id""",
        (client_id, uuid4(), status, total, when - timedelta(days=35), when if status != "PENDING" else None,
         owner_id if status != "PENDING" else None, "PAY_ON_PICKUP" if pickup else None),
    ).fetchone()["id"]
    with db.cursor() as cursor:
        cursor.executemany(
            """INSERT INTO order_items (order_id, product_id, product_name, quantity, unit_price_cop)
               VALUES (%s, %s, %s, %s, %s)""",
            [(order_id, *item) for item in items],
        )


def test_statistics_are_owner_only_and_fill_empty_periods(workshop):
    api, owner, customer, *_ = workshop
    endpoint = f"{PREFIX}/statistics"
    assert api.get(endpoint).status_code == 401
    assert api.get(endpoint, headers=customer).status_code == 403
    for days in ("0", "8", "31", "thirty"):
        assert api.get(endpoint, headers=owner, params={"days": days}).status_code == 422
    day = _stats(api, owner, 1)
    expected = [{"label": f"{hour:02d}:00", "totalCop": "0"} for hour in range(0, 24, 4)]
    assert day == {
        "sales": {
            "totalCop": "0", "averageTicketCop": "0", "orderCount": 0, "unitsSold": 0, "series": expected,
            "topProducts": [],
        },
        "inventory": {
            "productCount": 0, "totalUnits": 0, "availableCount": 0, "lowStockCount": 0,
            "outOfStockCount": 0, "lowStockLimit": 3, "items": [],
        },
    }
    week = _stats(api, owner, 7)["sales"]
    assert week["series"] == [{"label": f"{day:02d}/11", "totalCop": "0"} for day in range(22, 29)]
    assert api.get(endpoint, headers=owner).json()["sales"] == week
    assert len(_stats(api, owner, 30)["sales"]["series"]) == 30


def test_paid_completion_date_bogota_boundaries_and_inventory(workshop):
    api, owner, _, *users = workshop
    with open_database() as db, db.transaction():
        filter_id = _product(db, "Filtro actual", "Filtros", 3)
        brake_id = _product(db, "Freno actual", "Frenos", 5)
        empty_id = _product(db, "Kit sin existencias", "Motor", 0)
        archived = _product(db, "Filtro retirado", "Filtros", 50, active=False)

        _order(db, users, -30, 23, [(filter_id, "No entra en el mes", 1, 7_777)])
        _order(db, users, -29, 0, [(filter_id, "Filtro anterior", 2, 1_000)])
        _order(db, users, -6, 0, [(archived, "Filtro vendido antes de retirarse", 1, 5_000)])
        _order(db, users, -2, 12, [(filter_id, "Filtro anterior", 1, 1_000), (brake_id, "Juego de freno anterior", 2, 1_500)])
        _order(db, users, 0, 0, [(filter_id, "Filtro anterior", 2, 1_100)])
        _order(db, users, 0, 12, [(brake_id, "Juego de freno vendido", 1, 2_000)])
        _order(db, users, 0, 20, [(filter_id, "Filtro de venta más reciente", 1, 1_200)])
        _order(db, users, 1, 0, [(filter_id, "Día siguiente excluido", 1, 6_800)])
        for status, pickup in (("PENDING", True), ("CONFIRMED", True), ("REJECTED", True), ("CONFIRMED", False)):
            _order(db, users, 0, 9, [(filter_id, "Pedido sin pago", 1, 9_999)], status=status, pickup=pickup)

    day = _stats(api, owner, 1)
    assert day["sales"] == {
        "totalCop": "5400", "averageTicketCop": "1800", "orderCount": 3, "unitsSold": 4,
        "series": [
            {"label": f"{hour:02d}:00", "totalCop": str(total)}
            for hour, total in zip(range(0, 24, 4), (2_200, 0, 0, 2_000, 0, 1_200))
        ],
        "topProducts": [
            {"productId": filter_id, "name": "Filtro de venta más reciente", "quantity": 3, "totalCop": "3400"},
            {"productId": brake_id, "name": "Juego de freno vendido", "quantity": 1, "totalCop": "2000"},
        ],
    }
    assert day["inventory"] == {
        "productCount": 3, "totalUnits": 8, "availableCount": 2, "lowStockCount": 1,
        "outOfStockCount": 1, "lowStockLimit": 3,
        "items": [
            {"id": filter_id, "name": "Filtro actual", "category": "Filtros", "stock": 3},
            {"id": brake_id, "name": "Freno actual", "category": "Frenos", "stock": 5},
            {"id": empty_id, "name": "Kit sin existencias", "category": "Motor", "stock": 0},
        ],
    }
    week = _stats(api, owner, 7)
    month = _stats(api, owner, 30)
    assert week["inventory"] == month["inventory"] == day["inventory"]
    assert (week["sales"]["totalCop"], week["sales"]["orderCount"], week["sales"]["unitsSold"]) == ("14400", 5, 8)
    assert [point["totalCop"] for point in week["sales"]["series"]] == ["5000", "0", "0", "0", "4000", "0", "5400"]
    assert week["sales"]["topProducts"][-1] == {
        "productId": archived, "name": "Filtro vendido antes de retirarse", "quantity": 1, "totalCop": "5000",
    }
    assert (month["sales"]["totalCop"], month["sales"]["averageTicketCop"], month["sales"]["unitsSold"]) == ("16400", "2733", 10)
    assert month["sales"]["series"][0] == {"label": "30/10", "totalCop": "2000"}


def test_top_five_and_money_above_signed_64_bits(workshop):
    api, owner, _, *users = workshop
    high_price = 9_000_000_000_000_000_000
    with open_database() as db, db.transaction():
        featured = _product(db, "Repuesto destacado", "Motor", 2_000_000_000)
        for hour in (8, 10):
            _order(db, users, 0, hour, [(featured, "Repuesto vendido", 1, high_price)])
        for item in range(5):
            product_id = _product(db, f"Producto {item}", "Motor", 2_000_000_000)
            _order(db, users, 0, 12, [(product_id, f"Producto {item}", 1, 1 + item)])

    report = _stats(api, owner, 1)
    sales = report["sales"]
    assert sales["totalCop"] == "18000000000000000015"
    assert sales["averageTicketCop"] == "2571428571428571431"
    assert sales["unitsSold"] == sales["orderCount"] == 7
    assert [item["name"] for item in sales["topProducts"]] == [
        "Repuesto vendido", "Producto 4", "Producto 3", "Producto 2", "Producto 1",
    ]
    assert sales["topProducts"][0]["totalCop"] == "18000000000000000000"
    assert report["inventory"]["totalUnits"] == 12_000_000_000
