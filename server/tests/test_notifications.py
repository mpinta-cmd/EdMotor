import os
import secrets
from concurrent.futures import ThreadPoolExecutor, wait
from datetime import UTC, datetime, timedelta
from threading import Event
from uuid import uuid4

import psycopg
import pytest
from fastapi.testclient import TestClient
from psycopg import sql
from psycopg.conninfo import conninfo_to_dict, make_conninfo

from edmotor.auth import bootstrap_owner
from edmotor.db import migrate, open_database
from edmotor.notifications import publish_notification


PREFIX = "/api/v1"


def _authorize(response, expected_status):
    assert response.status_code == expected_status
    return {"Authorization": f"Bearer {response.json()['token']}"}


@pytest.fixture
def notifications(monkeypatch):
    dsn = os.environ.get("EDMOTOR_TEST_DATABASE_URL")
    if not dsn:
        pytest.skip("Define EDMOTOR_TEST_DATABASE_URL para un PostgreSQL de prueba.")
    if conninfo_to_dict(dsn).get("host") not in {"127.0.0.1", "localhost", "::1"}:
        raise ValueError("Estas pruebas requieren un PostgreSQL desechable local.")
    from edmotor.main import app

    schema = f"edmotor_test_{secrets.token_hex(8)}"
    with psycopg.connect(dsn, autocommit=True) as admin:
        admin.execute(sql.SQL("CREATE SCHEMA {}").format(sql.Identifier(schema)))
        try:
            monkeypatch.setenv("EDMOTOR_DATABASE_URL", make_conninfo(dsn, options=f"-csearch_path={schema}"))
            password = secrets.token_urlsafe(24)
            with open_database() as database:
                migrate(database)
                bootstrap_owner(database, "edmotor", "EdMotor", password)
            with TestClient(app) as api:
                owner = _authorize(api.post(f"{PREFIX}/auth/login", json={
                    "username": "edmotor", "password": password,
                }), 200)
                customers = [
                    _authorize(api.post(f"{PREFIX}/auth/register", json={
                        "username": username, "displayName": name, "password": secrets.token_urlsafe(24),
                    }), 201)
                    for username, name in (("cliente_uno", "Cliente Uno"), ("cliente_dos", "Cliente Dos"))
                ]
                yield api, owner, *customers
        finally:
            admin.execute(sql.SQL("DROP SCHEMA {} CASCADE").format(sql.Identifier(schema)))


def _feed(api, headers, **params):
    response = api.get(f"{PREFIX}/notifications", headers=headers, params=params)
    assert response.status_code == 200
    assert response.headers["cache-control"] == "no-store"
    events = response.json()
    assert all(set(event) == {"id", "kind", "targetId", "clientName", "createdAtMillis"} for event in events)
    assert all(event["createdAtMillis"] > 0 for event in events)
    assert all(first["id"] < second["id"] for first, second in zip(events, events[1:]))
    return events


def _appointment_request(api, customer, *, day=2):
    vehicle = api.post(f"{PREFIX}/vehicles", headers=customer, json={
        "brand": "Chevrolet", "model": "Aveo", "year": 2018, "plate": "QAAV18",
    })
    assert vehicle.status_code == 201
    scheduled = (datetime.now(UTC) + timedelta(days=day)).replace(hour=14, minute=0, second=0, microsecond=0)
    return {
        "requestId": str(uuid4()), "vehicleId": vehicle.json()["id"],
        "serviceType": "Revisión general", "scheduledAtMillis": int(scheduled.timestamp()) * 1000,
    }


def test_appointments_notify_recipient_and_rebooking_rearms_confirmation(notifications):
    api, owner, customer, other = notifications
    assert api.get(f"{PREFIX}/notifications").status_code == 401
    for params in ({"after": -1}, {"after": 2**63}, {"limit": 0}, {"limit": 101}):
        assert api.get(f"{PREFIX}/notifications", headers=owner, params=params).status_code == 422

    body = _appointment_request(api, customer)
    submitted = api.post(f"{PREFIX}/appointments", headers=customer, json=body)
    assert submitted.status_code == 201
    appointment = submitted.json()
    assert api.post(f"{PREFIX}/appointments", headers=customer, json=body).json() == appointment
    assert _feed(api, customer) == _feed(api, other) == []
    owner_feed = _feed(api, owner)
    assert [(event["kind"], event["targetId"], event["clientName"]) for event in owner_feed] == [
        ("APPOINTMENT_REQUESTED", appointment["id"], "Cliente Uno")
    ]

    path = f"{PREFIX}/appointments/{appointment['id']}"
    confirmation = {"version": appointment["version"], "action": "CONFIRM"}
    assert api.patch(path, headers=other, json=confirmation).status_code == 403
    accepted = api.patch(path, headers=owner, json=confirmation)
    assert accepted.status_code == 200
    assert api.patch(path, headers=owner, json=confirmation).status_code == 409
    customer_feed = _feed(api, customer)
    assert [(event["kind"], event["targetId"], event["clientName"]) for event in customer_feed] == [
        ("APPOINTMENT_ACCEPTED", appointment["id"], None)
    ]

    moved_at = body["scheduledAtMillis"] + 1_800_000
    remade = api.patch(path, headers=customer, json={
        "version": accepted.json()["version"], "action": "RESCHEDULE", "scheduledAtMillis": moved_at,
    })
    assert remade.status_code == 200 and remade.json()["status"] == "PENDING"
    assert api.patch(path, headers=customer, json={
        "version": remade.json()["version"], "action": "RESCHEDULE", "scheduledAtMillis": moved_at,
    }).json() == remade.json()
    assert api.patch(path, headers=owner, json={
        "version": remade.json()["version"], "action": "CONFIRM",
    }).status_code == 200
    paging = _feed(api, owner, after=owner_feed[0]["id"], limit=1)
    assert [(event["kind"], event["targetId"]) for event in paging] == [("APPOINTMENT_REQUESTED", appointment["id"])]
    assert _feed(api, owner, after=paging[0]["id"]) == []
    assert [event["kind"] for event in _feed(api, customer)] == ["APPOINTMENT_ACCEPTED", "APPOINTMENT_ACCEPTED"]

    second = api.post(f"{PREFIX}/appointments", headers=other, json=_appointment_request(api, other, day=3))
    assert second.status_code == 201
    rejected = api.patch(f"{PREFIX}/appointments/{second.json()['id']}", headers=owner, json={
        "version": second.json()["version"], "action": "REJECT",
    })
    assert rejected.status_code == 200
    assert [(event["kind"], event["targetId"], event["clientName"]) for event in _feed(api, other)] == [
        ("APPOINTMENT_REJECTED", second.json()["id"], None)
    ]
    assert len(_feed(api, customer)) == 2


def test_orders_notify_workshop_and_only_the_actual_buyer(notifications):
    api, owner, customer, other = notifications
    created = api.post(f"{PREFIX}/products", headers=owner, json={
        "name": "Filtro QA avisos", "description": "Repuesto de prueba", "category": "Filtros",
        "priceCop": 27_500, "stock": 10,
    })
    assert created.status_code == 201
    product_id = created.json()["id"]
    pickup = {
        "requestId": str(uuid4()), "items": [{"productId": product_id, "quantity": 2}], "expectedTotalCop": 55_000,
    }
    checkout = f"{PREFIX}/orders/checkout"
    first = api.post(checkout, headers=customer, json=pickup)
    assert first.status_code == 201
    order = first.json()
    assert api.post(checkout, headers=customer, json=pickup).json()["id"] == order["id"]
    assert api.post(checkout, headers=customer, json={**pickup, "expectedTotalCop": 54_500}).status_code == 409

    decision = f"{PREFIX}/orders/{order['id']}/decision"
    assert api.post(decision, headers=owner, json={"status": "COMPLETED"}).status_code == 409
    assert _feed(api, customer) == _feed(api, other) == []
    owner_events = _feed(api, owner)
    assert [(event["kind"], event["targetId"], event["clientName"]) for event in owner_events] == [
        ("ORDER_REQUESTED", order["id"], "Cliente Uno")
    ]
    for state in ("CONFIRMED", "CONFIRMED", "COMPLETED", "COMPLETED"):
        assert api.post(decision, headers=owner, json={"status": state}).status_code == 200
    assert _feed(api, other) == []
    assert [(event["kind"], event["targetId"], event["clientName"]) for event in _feed(api, customer)] == [
        ("ORDER_READY", order["id"], None)
    ]

    legacy = api.post(f"{PREFIX}/orders", headers=other, json={
        "requestId": str(uuid4()), "items": pickup["items"],
    })
    assert legacy.status_code == 201
    assert api.post(f"{PREFIX}/orders/{legacy.json()['id']}/decision", headers=owner, json={
        "status": "CONFIRMED",
    }).status_code == 200
    assert [(event["kind"], event["targetId"]) for event in _feed(api, other)] == [
        ("ORDER_ACCEPTED", legacy.json()["id"]),
    ]

    second = api.post(checkout, headers=customer, json={**pickup, "requestId": str(uuid4())})
    assert second.status_code == 201
    reject = f"{PREFIX}/orders/{second.json()['id']}/decision"
    for _ in range(2):
        assert api.post(reject, headers=owner, json={"status": "REJECTED"}).status_code == 200
    assert [(event["kind"], event["targetId"]) for event in _feed(api, customer)] == [
        ("ORDER_READY", order["id"]), ("ORDER_REJECTED", second.json()["id"]),
    ]
    assert [event["clientName"] for event in _feed(api, owner)] == ["Cliente Uno", "Cliente Dos", "Cliente Uno"]
    assert api.get(f"{PREFIX}/products").json()[0]["stock"] == 6


def test_cursor_cannot_advance_past_an_uncommitted_event(notifications):
    api, owner, customer, _ = notifications
    customer_id = api.get(f"{PREFIX}/auth/me", headers=customer).json()["id"]
    first_inserted = Event()
    second_attempting = Event()
    allow_commit = Event()

    def first():
        with open_database() as database, database.transaction():
            publish_notification(database, customer_id, "ORDER_ACCEPTED", 101)
            first_inserted.set()
            assert allow_commit.wait(8)

    def second():
        with open_database() as database, database.transaction():
            second_attempting.set()
            publish_notification(database, customer_id, "ORDER_ACCEPTED", 102)

    with ThreadPoolExecutor(max_workers=2) as pool:
        work_one = pool.submit(first)
        assert first_inserted.wait(8)
        work_two = pool.submit(second)
        try:
            assert second_attempting.wait(8)
            assert not wait([work_two], timeout=0.25).done
            assert _feed(api, customer) == _feed(api, owner) == []
        finally:
            allow_commit.set()
        work_one.result(timeout=8)
        work_two.result(timeout=8)

    page = _feed(api, customer, limit=1)
    assert [event["targetId"] for event in page] == [101]
    assert [event["targetId"] for event in _feed(api, customer, after=page[0]["id"])] == [102]
