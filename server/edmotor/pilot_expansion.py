"""Publish the additional pilot catalogue once, without changing existing inventory."""

import json
from pathlib import Path
from urllib.parse import urlsplit

from psycopg import Error

from .commerce import ProductDraft
from .db import Database, open_database
from .pilot_seed import PILOT_SEED_LOCK, PRODUCT_COUNT


CATALOG = Path(__file__).with_suffix(".json")
PRODUCT_FIELDS = {"name", "description", "category", "priceCop", "stock"}
REQUIRED_FIELDS = PRODUCT_FIELDS | {"sourceUrl"}
OPTIONAL_FIELDS = {"photoSourceUrl", "photo"}
SUPPLIER_PAGE_HOSTS = frozenset({
    "www.todorenaultmanizales.com", "filtroswilly.co", "www.filtroswilly.co",
    "genuineimports.net", "www.genuineimports.net", "osoriorepuestos.com", "www.osoriorepuestos.com",
})
SUPPLIER_PHOTO_HOSTS = SUPPLIER_PAGE_HOSTS | {
    "images.jumpseller.com", "cdnx.jumpseller.com", "cdn-productos.osoriorepuestos.com",
}
CATALOG_VERSION = 1
MAX_MANIFEST_BYTES = 1_000_000
MAX_SUPPLIER_URL = 2_048


def _supplier_url(value: object, allowed_hosts: frozenset[str]) -> str:
    if (
        not isinstance(value, str) or len(value) > MAX_SUPPLIER_URL or not value.startswith("https://")
        or not value.isascii() or any(ord(character) <= 32 or character in "\\\x7f" for character in value)
    ):
        raise ValueError("La ampliación del catálogo contiene un enlace de proveedor inválido.")
    parsed = urlsplit(value)
    if (
        parsed.hostname not in allowed_hosts or not parsed.path or parsed.username is not None or parsed.password is not None
        or parsed.port is not None or parsed.fragment
    ):
        raise ValueError("La ampliación del catálogo contiene un enlace de proveedor inválido.")
    return value


def _read_catalog() -> list[tuple[ProductDraft, str, str | None]]:
    with CATALOG.open("rb") as source:
        data = source.read(MAX_MANIFEST_BYTES + 1)
    if len(data) > MAX_MANIFEST_BYTES:
        raise ValueError("La ampliación del catálogo supera el tamaño permitido.")
    manifest = json.loads(data)
    if (
        not isinstance(manifest, dict) or set(manifest) != {"version", "products"}
        or type(manifest["version"]) is not int or manifest["version"] != CATALOG_VERSION
        or not isinstance(manifest["products"], list) or len(manifest["products"]) < PRODUCT_COUNT
    ):
        raise ValueError(f"El catálogo debe incluir al menos {PRODUCT_COUNT} repuestos adicionales.")

    products = []
    names = set()
    for row in manifest["products"]:
        if not isinstance(row, dict) or set(row) - OPTIONAL_FIELDS != REQUIRED_FIELDS or row.get("photo") is not None:
            raise ValueError("La ampliación del catálogo contiene campos inesperados.")
        product = ProductDraft.model_validate({key: row[key] for key in PRODUCT_FIELDS})
        name = (product.name.casefold(), product.category.casefold())
        if name in names or any("\x00" in field for field in (product.name, product.category, product.description)):
            raise ValueError("La ampliación del catálogo contiene repuestos duplicados o caracteres inválidos.")
        names.add(name)
        photo_url = row.get("photoSourceUrl")
        products.append((
            product,
            _supplier_url(row["sourceUrl"], SUPPLIER_PAGE_HOSTS),
            _supplier_url(photo_url, SUPPLIER_PHOTO_HOSTS) if photo_url is not None else None,
        ))
    return products


def seed_expansion(database: Database) -> int:
    with database.transaction():
        database.execute("SELECT pg_advisory_xact_lock(%s)", (PILOT_SEED_LOCK,))
        database.execute(
            """CREATE TABLE IF NOT EXISTS pilot_catalog_expansion (
                   version integer PRIMARY KEY CHECK (version > 0),
                   published_at timestamptz NOT NULL DEFAULT now()
               )"""
        )
        if database.execute(
            "SELECT 1 FROM pilot_catalog_expansion WHERE version = %s", (CATALOG_VERSION,)
        ).fetchone():
            return 0

        products = _read_catalog()
        if database.execute("SELECT 1 FROM users WHERE role = 'WORKSHOP'").fetchone() is None:
            raise ValueError("Inicializa el dueño del piloto antes de añadir los repuestos.")

        inserted = 0
        for product, source_url, photo_url in products:
            record = database.execute(
                """INSERT INTO products (
                       name, description, category, price_cop, stock, supplier_page_url, supplier_photo_url
                   ) VALUES (%s, %s, %s, %s, %s, %s, %s)
                   ON CONFLICT (lower(name), lower(category)) WHERE is_active DO NOTHING
                   RETURNING id""",
                (product.name, product.description, product.category, product.price_cop, product.stock, source_url, photo_url),
            ).fetchone()
            inserted += int(record is not None)

        database.execute("INSERT INTO pilot_catalog_expansion (version) VALUES (%s)", (CATALOG_VERSION,))
    return inserted


def main() -> None:
    try:
        with open_database() as database:
            inserted = seed_expansion(database)
    except (OSError, ValueError) as error:
        raise SystemExit(f"No se pudo leer la ampliación del catálogo: {error}") from None
    except Error as error:
        raise SystemExit(f"No se pudo añadir la ampliación del catálogo ({error.sqlstate or 'conexión'}).") from None
    print(f"Ampliación del catálogo aplicada. Se añadieron {inserted} repuestos.")


if __name__ == "__main__":
    main()
