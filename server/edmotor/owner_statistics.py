"""Read-only sales and inventory statistics for the workshop."""

from datetime import date, datetime, time, timedelta
from typing import Annotated, Literal
from zoneinfo import ZoneInfo

from fastapi import APIRouter, Depends, Query, Response
from pydantic import BaseModel

from .auth import Db, User, require_owner
from .commerce import PAY_ON_PICKUP
from .db import Database


router = APIRouter(tags=["estadísticas"])
Owner = Annotated[User, Depends(require_owner)]
BUSINESS_TIMEZONE = ZoneInfo("America/Bogota")
LOW_STOCK_LIMIT = 3
PAID_ORDER_FILTER = """
    status = 'COMPLETED' AND payment_method = %s
    AND reviewed_at >= %s AND reviewed_at < %s
"""


class SalesPoint(BaseModel):
    label: str
    totalCop: str


class TopProduct(BaseModel):
    productId: int
    name: str
    quantity: int
    totalCop: str


class SalesStatistics(BaseModel):
    totalCop: str
    averageTicketCop: str
    orderCount: int
    unitsSold: int
    series: list[SalesPoint]
    topProducts: list[TopProduct]


class InventoryItem(BaseModel):
    id: int
    name: str
    category: str
    stock: int


class InventoryStatistics(BaseModel):
    productCount: int
    totalUnits: int
    availableCount: int
    lowStockCount: int
    outOfStockCount: int
    lowStockLimit: int
    items: list[InventoryItem]


class OwnerStatistics(BaseModel):
    sales: SalesStatistics
    inventory: InventoryStatistics


def _sales_statistics(db: Database, today: date, days: int) -> SalesStatistics:
    first_date = today - timedelta(days=days - 1)
    start = datetime.combine(first_date, time.min, BUSINESS_TIMEZONE)
    end = datetime.combine(today + timedelta(days=1), time.min, BUSINESS_TIMEZONE)
    paid_scope = (PAY_ON_PICKUP, start, end)

    buckets = db.execute(
        f"""
        SELECT CASE WHEN %s THEN extract(hour FROM local_time)::integer / 4
                    ELSE local_time::date - %s::date END AS bucket,
               sum(total_cop) AS total_cop, count(*) AS order_count
        FROM (
            SELECT total_cop, timezone(%s, reviewed_at) AS local_time
            FROM orders WHERE {PAID_ORDER_FILTER}
        ) AS paid
        GROUP BY 1
        """,
        (days == 1, first_date, BUSINESS_TIMEZONE.key, *paid_scope),
    ).fetchall()
    leaders = db.execute(
        f"""
        WITH product_sales AS (
            SELECT item.product_id,
                   (array_agg(item.product_name ORDER BY paid.reviewed_at DESC, paid.id DESC))[1] AS name,
                   sum(item.quantity) AS quantity,
                   sum(item.quantity::numeric * item.unit_price_cop) AS total_cop
            FROM (SELECT id, reviewed_at FROM orders WHERE {PAID_ORDER_FILTER}) AS paid
            JOIN order_items AS item ON item.order_id = paid.id
            GROUP BY item.product_id
        )
        SELECT *, sum(quantity) OVER () AS units_sold
        FROM product_sales
        ORDER BY quantity DESC, total_cop DESC, product_id
        LIMIT 5
        """,
        paid_scope,
    ).fetchall()

    totals_by_bucket = {row["bucket"]: int(row["total_cop"]) for row in buckets}
    total = sum(totals_by_bucket.values())
    count = sum(row["order_count"] for row in buckets)
    average = 0
    if count:
        pesos, remainder = divmod(total, count)
        average = pesos + int(remainder * 2 >= count)
    labels = [f"{hour:02d}:00" for hour in range(0, 24, 4)] if days == 1 else [
        (first_date + timedelta(days=offset)).strftime("%d/%m") for offset in range(days)
    ]
    return SalesStatistics(
        totalCop=str(total),
        averageTicketCop=str(average),
        orderCount=count,
        unitsSold=int(leaders[0]["units_sold"]) if leaders else 0,
        series=[
            SalesPoint(label=label, totalCop=str(totals_by_bucket.get(index, 0)))
            for index, label in enumerate(labels)
        ],
        topProducts=[
            TopProduct(
                productId=row["product_id"], name=row["name"], quantity=row["quantity"], totalCop=str(row["total_cop"]),
            )
            for row in leaders
        ],
    )


def _inventory_statistics(db: Database) -> InventoryStatistics:
    items = db.execute(
        "SELECT id, name, category, stock FROM products WHERE is_active ORDER BY lower(name), id"
    ).fetchall()
    available = sum(item["stock"] > 0 for item in items)
    return InventoryStatistics(
        productCount=len(items),
        totalUnits=sum(item["stock"] for item in items),
        availableCount=available,
        lowStockCount=sum(1 <= item["stock"] <= LOW_STOCK_LIMIT for item in items),
        outOfStockCount=len(items) - available,
        lowStockLimit=LOW_STOCK_LIMIT,
        items=[InventoryItem(**item) for item in items],
    )


@router.get("/statistics")
def owner_statistics(
    db: Db, _owner: Owner, response: Response,
    days: Annotated[Literal["1", "7", "30"], Query()] = "7",
) -> OwnerStatistics:
    response.headers["Cache-Control"] = "no-store"
    today = datetime.now(BUSINESS_TIMEZONE).date()
    with db.transaction():
        db.execute("SET TRANSACTION ISOLATION LEVEL REPEATABLE READ, READ ONLY")
        sales = _sales_statistics(db, today, int(days))
        inventory = _inventory_statistics(db)
    return OwnerStatistics(sales=sales, inventory=inventory)
