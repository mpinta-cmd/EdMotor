import json
import os
import secrets
from uuid import uuid4

import psycopg
import pytest
from fastapi.testclient import TestClient
from psycopg import sql
from psycopg.conninfo import conninfo_to_dict, make_conninfo

from edmotor import pilot_expansion
from edmotor.db import migrate, open_database
from edmotor.pilot_seed import PRODUCT_COUNT, seed


@pytest.fixture
def expansion_files(monkeypatch, tmp_path):
    catalog = tmp_path / "pilot_expansion.json"
    products = [
        {
            "name": f"Repuesto de ampliación {number + 1}",
            "description": "Descripción de prueba con referencia pendiente.",
            "category": "Filtros",
            "priceCop": 25_000 + number,
            "stock": 0,
            "sourceUrl": f"https://filtroswilly.co/repuestos/{number + 1}",
            "photoSourceUrl": f"https://images.jumpseller.com/repuestos/img/{number + 1}.webp" if number > 0 else None,
        }
        for number in range(PRODUCT_COUNT)
    ]
    catalog.write_text(json.dumps({"version": 1, "products": products}), encoding="utf-8")
    monkeypatch.setattr(pilot_expansion, "CATALOG", catalog)
    return products, catalog


@pytest.fixture
def pilot(monkeypatch):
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
            with open_database() as database:
                migrate(database)
                assert seed(database, secrets.token_urlsafe(24))
            with TestClient(app) as api:
                yield api
        finally:
            admin.execute(sql.SQL("DROP SCHEMA {} CASCADE").format(sql.Identifier(schema)))


def _products(api):
    response = api.get("/api/v1/products")
    assert response.status_code == 200
    return {product["id"]: product for product in response.json()}


@pytest.mark.parametrize("existing_activity", [False, True])
def test_expansion_preserves_pilot_catalog_and_runs_once(pilot, expansion_files, existing_activity):
    expansion, _ = expansion_files
    original_catalog = _products(pilot)
    assert len(original_catalog) == PRODUCT_COUNT
    if existing_activity:
        registered = pilot.post(
            "/api/v1/auth/register",
            json={"username": "cliente_catalogo", "displayName": "Cliente catálogo", "password": secrets.token_urlsafe(24)},
        )
        assert registered.status_code == 201
        headers = {"Authorization": f"Bearer {registered.json()['token']}"}
        original = next(product for product in original_catalog.values() if product["stock"] > 0)
        order = pilot.post(
            "/api/v1/orders/checkout",
            headers=headers,
            json={
                "requestId": str(uuid4()),
                "items": [{"productId": original["id"], "quantity": 1}],
                "expectedTotalCop": original["promotionPriceCop"] or original["priceCop"],
            },
        )
        assert order.status_code == 201
        old_orders = pilot.get("/api/v1/orders", headers=headers).json()
        with open_database() as database:
            database.execute(
                "INSERT INTO products (name, description, category, price_cop, stock) VALUES (%s, %s, %s, %s, %s)",
                (expansion[0]["name"].lower(), "Ficha gestionada por el dueño.", "Filtros", 31_700, 8),
            )

    before = _products(pilot)
    with open_database() as database:
        assert pilot_expansion.seed_expansion(database) == PRODUCT_COUNT - int(existing_activity)

    after = _products(pilot)
    assert len(after) == PRODUCT_COUNT * 2
    assert {product_id: after[product_id] for product_id in before} == before
    new = [product for product_id, product in after.items() if product_id not in before]
    proposed = {product["name"]: product for product in expansion}
    for product in new:
        source = proposed[product["name"]]
        assert product["version"] == 1 and product["stock"] == 0 and product["priceCop"] == source["priceCop"]
        assert product["imagePath"] is None
        assert product["supplierPageUrl"] == source["sourceUrl"]
        assert product.get("supplierPhotoUrl") == source["photoSourceUrl"]
    if existing_activity:
        assert pilot.get("/api/v1/orders", headers=headers).json() == old_orders

    with open_database() as database:
        assert pilot_expansion.seed_expansion(database) == 0
    assert _products(pilot) == after


def test_invalid_supplier_photo_url_leaves_catalog_unchanged_and_can_be_retried(pilot, expansion_files):
    products, catalog = expansion_files
    before = _products(pilot)
    valid_url = products[-1]["photoSourceUrl"]
    products[-1]["photoSourceUrl"] = "https://nombre:clave@images.jumpseller.com/repuesto.webp"
    catalog.write_text(json.dumps({"version": 1, "products": products}), encoding="utf-8")
    with open_database() as database, pytest.raises(ValueError, match="enlace de proveedor inválido"):
        pilot_expansion.seed_expansion(database)
    assert _products(pilot) == before
    products[-1]["photoSourceUrl"] = valid_url
    catalog.write_text(json.dumps({"version": 1, "products": products}), encoding="utf-8")
    with open_database() as database:
        assert pilot_expansion.seed_expansion(database) == PRODUCT_COUNT
    assert len(_products(pilot)) == PRODUCT_COUNT * 2
