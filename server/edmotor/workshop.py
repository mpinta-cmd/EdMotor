"""Vehicles, versioned workshop appointments, and their maintenance reports."""

import hashlib
import hmac
import json
from collections import defaultdict
from datetime import UTC, datetime, timedelta
from typing import Annotated, Literal
from uuid import UUID
from zoneinfo import ZoneInfo

from fastapi import APIRouter, Depends, HTTPException, Path, Query, Response
from psycopg import Connection
from pydantic import BaseModel, ConfigDict, Field, StringConstraints, field_validator

from .auth import require_owner, require_user
from .commerce import lock_order_products
from .db import get_db
from .notifications import notify_workshop, publish_notification
from .phones import PhoneInput, ensure_distinct_phones, normalize_phone

router = APIRouter(tags=["workshop"])

BOGOTA = ZoneInfo("America/Bogota")
EPOCH = datetime(1970, 1, 1, tzinfo=UTC)
MINIMUM_NOTICE = timedelta(minutes=15)
ACTIVE = ("PENDING", "CONFIRMED")
SERVICES = frozenset({
    "Revisión general",
    "Mantenimiento preventivo",
    "Diagnóstico",
    "Cambio de aceite",
    "Cambio de correa de distribución",
    "Frenos",
    "Neumáticos",
})
MAX_ID = 2**63 - 1
MAX_TIMESTAMP_MS = 253402300799999

Database = Annotated[Connection, Depends(get_db)]
Actor = Annotated[dict, Depends(require_user)]
Owner = Annotated[dict, Depends(require_owner)]
ResourceId = Annotated[int, Path(ge=1, le=MAX_ID)]
TimestampMillis = Annotated[int, Field(strict=True, ge=1, le=MAX_TIMESTAMP_MS)]
OdometerKm = Annotated[int, Field(strict=True, ge=0, le=2**31 - 1)]
NO_NULL_CHARACTERS = r"^[^\x00]*$"
LabelText = Annotated[
    str, StringConstraints(strip_whitespace=True, min_length=1, max_length=80, pattern=NO_NULL_CHARACTERS)
]
ReportText = Annotated[
    str, StringConstraints(strip_whitespace=True, min_length=1, max_length=4000, pattern=NO_NULL_CHARACTERS)
]
AppointmentStatus = Literal["PENDING", "CONFIRMED", "REJECTED", "COMPLETED"]
CopAmount = Annotated[int, Field(strict=True, ge=0, le=MAX_ID)]


class WorkshopRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")


class VehicleRequest(WorkshopRequest):
    brand: LabelText
    model: LabelText
    year: Annotated[int, Field(strict=True, ge=1886, le=9999)]
    plate: Annotated[str, StringConstraints(max_length=20, pattern=NO_NULL_CHARACTERS)] = ""

    @field_validator("plate", mode="before")
    @classmethod
    def normalize_plate(cls, value: object) -> object:
        if value is None:
            return ""
        return value.strip().upper() if isinstance(value, str) else value


class VehicleDto(BaseModel):
    id: int
    clientId: int
    clientName: str
    brand: str
    model: str
    year: int
    plate: str
    odometerKm: int | None
    odometerUpdatedAtMillis: int | None


class VehicleOdometerRequest(WorkshopRequest):
    odometerKm: OdometerKm


class AppointmentRequest(WorkshopRequest):
    requestId: UUID
    vehicleId: Annotated[int, Field(strict=True, ge=1, le=MAX_ID)]
    scheduledAtMillis: TimestampMillis
    serviceType: LabelText
    contactPhone: PhoneInput | None = None
    alternateContactPhone: PhoneInput | None = None


class AppointmentChange(WorkshopRequest):
    version: Annotated[int, Field(strict=True, ge=1, le=MAX_ID)]
    action: Literal["CONFIRM", "REJECT", "RESCHEDULE", "FINISH"]
    scheduledAtMillis: TimestampMillis | None = None


class AppointmentDto(BaseModel):
    id: int
    version: int
    vehicleId: int
    clientId: int
    clientName: str
    contactPhone: str | None
    alternateContactPhone: str | None
    vehicleBrand: str
    vehicleModel: str
    vehicleYear: int
    vehiclePlate: str
    serviceType: str
    scheduledAtMillis: int
    status: AppointmentStatus
    createdAtMillis: int
    updatedAtMillis: int
    finishedAtMillis: int | None


class AppointmentCustomerProfileDto(BaseModel):
    displayName: str
    avatarVersion: UUID | None


class MaintenancePartRequest(WorkshopRequest):
    productId: Annotated[int, Field(strict=True, ge=1, le=MAX_ID)] | None = None
    name: Annotated[
        str, StringConstraints(strip_whitespace=True, min_length=1, max_length=180, pattern=NO_NULL_CHARACTERS)
    ] | None = None
    quantity: Annotated[int, Field(strict=True, ge=1, le=10_000)]
    unitPriceCop: CopAmount | None = None


class MaintenanceRequest(WorkshopRequest):
    summary: ReportText
    mileageKm: OdometerKm | None = None
    nextOilChangeKm: OdometerKm | None = None
    nextTimingBeltChangeKm: OdometerKm | None = None
    laborCostCop: CopAmount = 0
    deductInventory: Annotated[bool, Field(strict=True)] = False
    parts: list[MaintenancePartRequest] = Field(default_factory=list, max_length=50)


class WalkInMaintenanceRequest(MaintenanceRequest):
    requestId: UUID
    serviceType: LabelText
    performedAtMillis: TimestampMillis | None = None


class MaintenancePartDto(BaseModel):
    productId: int | None
    name: str
    quantity: int
    unitPriceCop: int


class MaintenanceDto(BaseModel):
    id: int
    appointmentId: int | None
    vehicleId: int
    serviceType: str
    summary: str
    mileageKm: int | None
    nextOilChangeKm: int | None
    nextTimingBeltChangeKm: int | None
    createdAtMillis: int
    performedAtMillis: int
    laborCostCop: int
    deductInventory: bool
    parts: list[MaintenancePartDto]
    partsCostCop: int
    totalCostCop: int


APPOINTMENT_FIELDS = """
    a.id, a.version, a.client_id, a.vehicle_id, a.service_type, a.scheduled_at, a.status,
    a.created_at, a.updated_at, a.finished_at, u.display_name AS client_name,
    v.brand, v.model, v.year, v.plate,
    CASE WHEN a.contacts_configured THEN a.contact_phone ELSE p.phone END AS contact_phone,
    CASE WHEN a.contacts_configured THEN a.alternate_contact_phone ELSE p.alternate_phone END AS alternate_contact_phone
"""
APPOINTMENT_SELECT = f"""
    SELECT {APPOINTMENT_FIELDS}
    FROM appointments a
    JOIN vehicles v ON v.id = a.vehicle_id
    JOIN users u ON u.id = a.client_id
    LEFT JOIN user_profiles p ON p.user_id = a.client_id
"""
MAINTENANCE_FIELDS = """
    id, appointment_id, vehicle_id, service_type, summary, mileage_km,
    next_oil_change_km, next_timing_belt_change_km, created_at, performed_at,
    labor_cost_cop, deduct_inventory, parts_request_hash
"""
MAINTENANCE_SELECT = f"SELECT {MAINTENANCE_FIELDS} FROM maintenance_reports"


def _require_client(user: dict) -> None:
    if user["role"] != "CLIENT":
        raise HTTPException(403, "Solo un cliente puede realizar esta operación.")


def _client_scope(user: dict) -> int | None:
    return None if user["role"] == "WORKSHOP" else user["id"]


def _millis(instant: datetime) -> int:
    elapsed = instant - EPOCH
    return (elapsed.days * 86_400 + elapsed.seconds) * 1_000 + elapsed.microseconds // 1_000


def _vehicle_dto(row: dict) -> VehicleDto:
    updated = row["odometer_updated_at"]
    return VehicleDto(
        id=row["id"], clientId=row["client_id"], clientName=row["client_name"],
        brand=row["brand"], model=row["model"], year=row["year"], plate=row["plate"],
        odometerKm=row["odometer_km"], odometerUpdatedAtMillis=_millis(updated) if updated is not None else None,
    )


def _appointment_dto(row: dict) -> AppointmentDto:
    finished_at = row["finished_at"]
    return AppointmentDto(
        id=row["id"], version=row["version"], vehicleId=row["vehicle_id"],
        clientId=row["client_id"], clientName=row["client_name"],
        contactPhone=row["contact_phone"], alternateContactPhone=row["alternate_contact_phone"],
        vehicleBrand=row["brand"], vehicleModel=row["model"], vehicleYear=row["year"],
        vehiclePlate=row["plate"], serviceType=row["service_type"], status=row["status"],
        scheduledAtMillis=_millis(row["scheduled_at"]), createdAtMillis=_millis(row["created_at"]),
        updatedAtMillis=_millis(row["updated_at"]),
        finishedAtMillis=_millis(finished_at) if finished_at is not None else None,
    )


def _maintenance_dto(row: dict, parts: list[MaintenancePartDto]) -> MaintenanceDto:
    parts_cost = sum(part.quantity * part.unitPriceCop for part in parts)
    return MaintenanceDto(
        id=row["id"], appointmentId=row["appointment_id"], vehicleId=row["vehicle_id"],
        serviceType=row["service_type"], performedAtMillis=_millis(row["performed_at"]),
        summary=row["summary"], mileageKm=row["mileage_km"], nextOilChangeKm=row["next_oil_change_km"],
        nextTimingBeltChangeKm=row["next_timing_belt_change_km"], createdAtMillis=_millis(row["created_at"]),
        laborCostCop=row["labor_cost_cop"], deductInventory=row["deduct_inventory"], parts=parts,
        partsCostCop=parts_cost, totalCostCop=row["labor_cost_cop"] + parts_cost,
    )


def _booking_time(value: int, now: datetime, *, client: bool) -> datetime:
    instant = EPOCH + timedelta(milliseconds=value)
    local_time = instant.astimezone(BOGOTA)
    if (
        not 8 <= local_time.hour <= 17
        or local_time.minute not in (0, 30)
        or (local_time.hour == 17 and local_time.minute != 0)
        or local_time.second != 0
        or local_time.microsecond != 0
    ):
        raise HTTPException(422, "Elige una franja de 30 minutos entre las 08:00 y las 17:00, hora de Bogotá.")
    if client and instant < now + MINIMUM_NOTICE:
        raise HTTPException(422, "Selecciona un horario con al menos 15 minutos de anticipación.")
    if instant <= now:
        raise HTTPException(422, "Selecciona una fecha y una hora futuras.")
    return instant


def _appointment(db: Connection, appointment_id: int, user: dict, *, lock: bool = False) -> dict:
    client_id = _client_scope(user)
    condition = " WHERE a.id = %s"
    params = (appointment_id,)
    if client_id is not None:
        condition += " AND a.client_id = %s"
        params += (client_id,)
    if lock:
        condition += " FOR UPDATE OF a"
    row = db.execute(APPOINTMENT_SELECT + condition, params).fetchone()
    if row is None:
        raise HTTPException(404, "No se encontró la cita para este perfil.")
    return row


def _check_version(appointment: dict, version: int) -> None:
    if appointment["version"] != version:
        raise HTTPException(409, "La cita cambió. Actualiza la agenda y vuelve a intentarlo.")


def _request_digests(
    client_id: int, body: AppointmentRequest, contacts: tuple[str | None, str | None] | None,
) -> tuple[bytes, bytes]:
    key = hashlib.sha256(f"edmotor:appointment:v1:{client_id}:".encode() + body.requestId.bytes).digest()
    fields = f"{body.vehicleId}:{body.scheduledAtMillis}:{body.serviceType}".encode()
    if contacts is not None:
        fields += b":contacts:" + json.dumps(contacts, separators=(",", ":")).encode()
    return key, hashlib.sha256(body.requestId.bytes + fields).digest()


def _previous_appointment(db: Connection, request_key: bytes, payload_hash: bytes) -> AppointmentDto:
    previous = db.execute(
        f"""
        SELECT r.payload_hash, {APPOINTMENT_FIELDS}
        FROM appointment_requests r
        LEFT JOIN appointments a ON a.id = r.appointment_id
        LEFT JOIN vehicles v ON v.id = a.vehicle_id
        LEFT JOIN users u ON u.id = a.client_id
        LEFT JOIN user_profiles p ON p.user_id = a.client_id
        WHERE r.request_key = %s
        """,
        (request_key,),
    ).fetchone()
    if not hmac.compare_digest(bytes(previous["payload_hash"]), payload_hash):
        raise HTTPException(409, "El identificador de solicitud ya corresponde a otros datos.")
    if previous["id"] is None:
        raise HTTPException(410, "Esta solicitud ya fue cancelada. Crea una nueva para reservar otra cita.")
    return _appointment_dto(previous)


@router.get("/vehicles")
def list_vehicles(db: Database, user: Actor) -> list[VehicleDto]:
    client_id = _client_scope(user)
    rows = db.execute(
        """
        SELECT v.id, v.client_id, u.display_name AS client_name, v.brand, v.model, v.year, v.plate,
               v.odometer_km, v.odometer_updated_at
        FROM vehicles v JOIN users u ON u.id = v.client_id
        WHERE (%s::bigint IS NULL OR v.client_id = %s)
        ORDER BY v.id DESC
        """,
        (client_id, client_id),
    ).fetchall()
    return [_vehicle_dto(row) for row in rows]


@router.post("/vehicles", status_code=201)
def create_vehicle(body: VehicleRequest, db: Database, user: Actor) -> VehicleDto:
    _require_client(user)
    if body.year > datetime.now(BOGOTA).year + 1:
        raise HTTPException(422, "El año del vehículo no es válido.")
    with db.transaction():
        row = db.execute(
            """
            INSERT INTO vehicles(client_id, brand, model, year, plate)
            VALUES (%s, %s, %s, %s, %s)
            RETURNING id, client_id, brand, model, year, plate, odometer_km, odometer_updated_at
            """,
            (user["id"], body.brand, body.model, body.year, body.plate),
        ).fetchone()
        return _vehicle_dto({**row, "client_name": user["display_name"]})


@router.patch("/vehicles/{vehicle_id}/odometer")
def confirm_vehicle_odometer(
    vehicle_id: ResourceId, body: VehicleOdometerRequest, db: Database, user: Actor,
) -> VehicleDto:
    _require_client(user)
    # The client's new confirmation may correct a previously mistyped value.
    row = db.execute(
        """
        UPDATE vehicles
        SET odometer_km = %s, odometer_updated_at = clock_timestamp()
        WHERE id = %s AND client_id = %s
        RETURNING id, client_id, brand, model, year, plate, odometer_km, odometer_updated_at
        """,
        (body.odometerKm, vehicle_id, user["id"]),
    ).fetchone()
    if row is None:
        raise HTTPException(404, "No se encontró el vehículo en tu garaje.")
    return _vehicle_dto({**row, "client_name": user["display_name"]})


@router.delete("/vehicles/{vehicle_id}", status_code=204)
def delete_vehicle(vehicle_id: ResourceId, db: Database, user: Actor) -> Response:
    """Elimina un vehículo registrado por error. Solo si no tiene citas ni mantenimientos."""
    _require_client(user)
    with db.transaction():
        vehicle = db.execute(
            "SELECT id FROM vehicles WHERE id = %s AND client_id = %s FOR UPDATE",
            (vehicle_id, user["id"]),
        ).fetchone()
        if vehicle is None:
            raise HTTPException(404, "No se encontró el vehículo en tu garaje.")
        in_use = db.execute(
            """
            SELECT EXISTS (SELECT 1 FROM appointments WHERE vehicle_id = %s)
                OR EXISTS (SELECT 1 FROM maintenance_reports WHERE vehicle_id = %s) AS in_use
            """,
            (vehicle_id, vehicle_id),
        ).fetchone()
        if in_use["in_use"]:
            raise HTTPException(409, "Este vehículo tiene citas o mantenimientos registrados y no se puede eliminar.")
        db.execute("DELETE FROM vehicles WHERE id = %s AND client_id = %s", (vehicle_id, user["id"]))
    return Response(status_code=204)


@router.get("/appointments")
def list_appointments(db: Database, user: Actor) -> list[AppointmentDto]:
    client_id = _client_scope(user)
    rows = db.execute(
        APPOINTMENT_SELECT + """
        WHERE (%s::bigint IS NULL OR a.client_id = %s)
        ORDER BY a.scheduled_at, a.id
        """,
        (client_id, client_id),
    ).fetchall()
    return [_appointment_dto(row) for row in rows]


@router.get("/appointments/{appointment_id}/customer-profile")
def read_appointment_customer_profile(
    appointment_id: ResourceId, db: Database, _owner: Owner,
) -> AppointmentCustomerProfileDto:
    profile = db.execute(
        """
        SELECT u.display_name AS "displayName", p.avatar_version AS "avatarVersion"
        FROM appointments a
        JOIN users u ON u.id = a.client_id
        LEFT JOIN user_profiles p ON p.user_id = a.client_id
        WHERE a.id = %s
        """,
        (appointment_id,),
    ).fetchone()
    if profile is None:
        raise HTTPException(404, "No se encontró la cita para este perfil.")
    return AppointmentCustomerProfileDto(**profile)


@router.get("/appointments/{appointment_id}/customer-profile/avatar", response_class=Response)
def read_appointment_customer_avatar(appointment_id: ResourceId, db: Database, _owner: Owner) -> Response:
    profile = db.execute(
        """
        SELECT p.avatar_data
        FROM appointments a
        JOIN user_profiles p ON p.user_id = a.client_id
        WHERE a.id = %s AND p.avatar_data IS NOT NULL
        """,
        (appointment_id,),
    ).fetchone()
    if profile is None:
        raise HTTPException(404, "No se encontró una foto de perfil para esta cita.")
    return Response(profile["avatar_data"], media_type="image/jpeg", headers={"X-Content-Type-Options": "nosniff"})


@router.post("/appointments", status_code=201)
def create_appointment(body: AppointmentRequest, db: Database, user: Actor) -> AppointmentDto:
    _require_client(user)
    phone = normalize_phone(body.contactPhone)
    alternate = normalize_phone(body.alternateContactPhone)
    ensure_distinct_phones(phone, alternate)
    contacts_configured = bool({"contactPhone", "alternateContactPhone"} & body.model_fields_set)
    request_key, payload_hash = _request_digests(user["id"], body, (phone, alternate) if contacts_configured else None)
    with db.transaction():
        claimed = db.execute(
            """
            INSERT INTO appointment_requests(request_key, payload_hash)
            VALUES (%s, %s) ON CONFLICT (request_key) DO NOTHING
            RETURNING request_key
            """,
            (request_key, payload_hash),
        ).fetchone() is not None
        if not claimed:
            return _previous_appointment(db, request_key, payload_hash)

        if body.serviceType not in SERVICES:
            raise HTTPException(422, "Selecciona un tipo de servicio válido.")
        now = datetime.now(UTC)
        scheduled_at = _booking_time(body.scheduledAtMillis, now, client=True)
        vehicle = db.execute(
            "SELECT id FROM vehicles WHERE id = %s AND client_id = %s",
            (body.vehicleId, user["id"]),
        ).fetchone()
        if vehicle is None:
            raise HTTPException(404, "Selecciona un vehículo registrado en tu garaje.")
        appointment = db.execute(
            """
            INSERT INTO appointments(
                vehicle_id, client_id, service_type, scheduled_at, created_at, updated_at,
                contacts_configured, contact_phone, alternate_contact_phone
            )
            VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s)
            ON CONFLICT (client_id) WHERE status IN ('PENDING', 'CONFIRMED') DO NOTHING
            RETURNING id
            """,
            (body.vehicleId, user["id"], body.serviceType, scheduled_at, now, now, contacts_configured, phone, alternate),
        ).fetchone()
        if appointment is None:
            raise HTTPException(409, "Ya tienes una cita activa. Gestiona esa cita antes de solicitar otra.")
        db.execute(
            "UPDATE appointment_requests SET appointment_id = %s WHERE request_key = %s",
            (appointment["id"], request_key),
        )
        notify_workshop(db, "APPOINTMENT_REQUESTED", appointment["id"], user["display_name"])
        return _appointment_dto(_appointment(db, appointment["id"], user))


@router.patch("/appointments/{appointment_id}")
def change_appointment(
    appointment_id: ResourceId, body: AppointmentChange, db: Database, user: Actor,
) -> AppointmentDto:
    workshop = user["role"] == "WORKSHOP"
    if body.action != "RESCHEDULE" and not workshop:
        raise HTTPException(403, "Solo el taller puede revisar o terminar citas.")
    if (body.scheduledAtMillis is not None) != (body.action == "RESCHEDULE"):
        raise HTTPException(422, "Indica el horario únicamente al reagendar la cita.")

    with db.transaction():
        target = _appointment(db, appointment_id, user, lock=True)
        _check_version(target, body.version)
        now = datetime.now(UTC)
        status = target["status"]
        scheduled_at = target["scheduled_at"]
        finished_at = None

        if body.action == "RESCHEDULE":
            if status not in ACTIVE:
                raise HTTPException(409, "Esta cita ya no se puede reagendar.")
            next_time = _booking_time(body.scheduledAtMillis, now, client=not workshop)
            if next_time == scheduled_at:
                return _appointment_dto(target)
            scheduled_at = next_time
            if not workshop:
                status = "PENDING"
        elif body.action == "FINISH":
            if status != "CONFIRMED" or scheduled_at > now:
                raise HTTPException(409, "Solo puedes terminar una cita confirmada desde la hora pactada.")
            status = "COMPLETED"
            finished_at = now
        else:
            if status != "PENDING":
                raise HTTPException(409, "La solicitud ya no está pendiente.")
            if body.action == "CONFIRM" and scheduled_at <= now:
                raise HTTPException(409, "Reagenda la cita a una hora futura antes de confirmarla.")
            status = "CONFIRMED" if body.action == "CONFIRM" else "REJECTED"

        db.execute(
            """
            UPDATE appointments
            SET status = %s, scheduled_at = %s, finished_at = %s,
                updated_at = GREATEST(updated_at, %s), version = version + 1
            WHERE id = %s
            """,
            (status, scheduled_at, finished_at, now, appointment_id),
        )
        revision = target["version"] + 1
        if body.action in {"CONFIRM", "REJECT"}:
            kind = "APPOINTMENT_ACCEPTED" if status == "CONFIRMED" else "APPOINTMENT_REJECTED"
            publish_notification(db, target["client_id"], kind, appointment_id, revision=revision)
        elif body.action == "RESCHEDULE" and not workshop:
            notify_workshop(db, "APPOINTMENT_REQUESTED", appointment_id, user["display_name"], revision=revision)
        return _appointment_dto(_appointment(db, appointment_id, user))


@router.delete("/appointments/{appointment_id}", status_code=204)
def cancel_appointment(
    appointment_id: ResourceId, version: Annotated[int, Query(ge=1, le=MAX_ID)], db: Database, user: Actor,
) -> Response:
    with db.transaction():
        target = _appointment(db, appointment_id, user, lock=True)
        _check_version(target, version)
        if target["status"] not in ACTIVE:
            raise HTTPException(409, "Esta cita ya no se puede cancelar.")
        db.execute("DELETE FROM appointments WHERE id = %s", (appointment_id,))
    return Response(status_code=204)


def _maintenance_parts(db: Connection, report_ids: list[int]) -> defaultdict[int, list[MaintenancePartDto]]:
    parts_by_report: defaultdict[int, list[MaintenancePartDto]] = defaultdict(list)
    if report_ids:
        rows = db.execute(
            """
            SELECT report_id, product_id, product_name, quantity, unit_price_cop
            FROM maintenance_report_parts WHERE report_id = ANY(%s::bigint[])
            ORDER BY report_id, line_number
            """,
            (report_ids,),
        )
        for row in rows:
            parts_by_report[row["report_id"]].append(MaintenancePartDto(
                productId=row["product_id"], name=row["product_name"],
                quantity=row["quantity"], unitPriceCop=row["unit_price_cop"],
            ))
    return parts_by_report


@router.get("/maintenance")
def list_maintenance(db: Database, user: Actor) -> list[MaintenanceDto]:
    client_id = _client_scope(user)
    rows = db.execute(
        MAINTENANCE_SELECT + """
        WHERE (%s::bigint IS NULL OR vehicle_id IN (SELECT id FROM vehicles WHERE client_id = %s))
        ORDER BY created_at DESC, id DESC
        """,
        (client_id, client_id),
    ).fetchall()
    parts_by_report = _maintenance_parts(db, [row["id"] for row in rows])
    return [_maintenance_dto(row, parts_by_report[row["id"]]) for row in rows]


def _check_maintenance_mileage(body: MaintenanceRequest) -> None:
    for next_change in (body.nextOilChangeKm, body.nextTimingBeltChangeKm):
        if next_change is not None and (body.mileageKm is None or next_change <= body.mileageKm):
            raise HTTPException(422, "El kilometraje del próximo cambio debe superar el kilometraje del servicio.")


def _parts_request_hash(body: MaintenanceRequest) -> bytes | None:
    catalog_ids = [part.productId for part in body.parts if part.productId is not None]
    if len(set(catalog_ids)) != len(catalog_ids):
        raise HTTPException(422, "Cada repuesto del catálogo debe aparecer una sola vez en el informe.")
    if body.deductInventory and not catalog_ids:
        raise HTTPException(422, "Selecciona al menos un repuesto del inventario para descontar existencias.")
    if any(part.productId is None and (part.name is None or part.unitPriceCop is None) for part in body.parts):
        raise HTTPException(422, "Indica el nombre y el precio unitario de cada repuesto ingresado manualmente.")
    if not body.parts:
        return None
    # Compare the submitted options on retry while preserving the originally recorded catalogue prices.
    payload = [
        (part.productId, part.name if part.productId is None else None, part.quantity, part.unitPriceCop)
        for part in body.parts
    ]
    return hashlib.sha256(json.dumps(payload, separators=(",", ":")).encode()).digest()


def _save_maintenance_parts(
    db: Connection, report_id: int, body: MaintenanceRequest,
) -> list[MaintenancePartDto]:
    if not body.parts:
        return []
    product_ids = [part.productId for part in body.parts if part.productId is not None]
    products = {
        row["id"]: row
        for row in lock_order_products(db, product_ids, for_update=body.deductInventory)
    } if product_ids else {}
    parts = []
    for part in body.parts:
        name, unit_price = part.name, part.unitPriceCop
        if part.productId is not None:
            product = products.get(part.productId)
            if product is None:
                raise HTTPException(409, "Un repuesto seleccionado ya no está disponible en el catálogo.")
            name = product["name"]
            if body.deductInventory and product["stock"] < part.quantity:
                raise HTTPException(409, f"No hay suficientes unidades de {name}. Disponibles: {product['stock']}.")
            if unit_price is None:
                unit_price = product["unit_price"]
        parts.append(MaintenancePartDto(
            productId=part.productId, name=name, quantity=part.quantity, unitPriceCop=unit_price,
        ))
    if body.laborCostCop + sum(part.quantity * part.unitPriceCop for part in parts) > MAX_ID:
        raise HTTPException(422, "El valor total del mantenimiento supera el máximo permitido.")
    with db.cursor() as cursor:
        cursor.executemany(
            """
            INSERT INTO maintenance_report_parts(report_id, line_number, product_id, product_name, quantity, unit_price_cop)
            VALUES (%s, %s, %s, %s, %s, %s)
            """,
            [(report_id, line, part.productId, part.name, part.quantity, part.unitPriceCop)
             for line, part in enumerate(parts, start=1)],
        )
    if body.deductInventory:
        db.execute(
            """
            UPDATE products p SET stock = p.stock - i.quantity, version = p.version + 1, updated_at = clock_timestamp()
            FROM maintenance_report_parts i WHERE i.report_id = %s AND p.id = i.product_id
            """,
            (report_id,),
        )
    return parts


def _same_maintenance_details(row: dict, body: MaintenanceRequest, parts_request_hash: bytes | None) -> bool:
    return (
        row["summary"] == body.summary
        and row["mileage_km"] == body.mileageKm
        and row["next_oil_change_km"] == body.nextOilChangeKm
        and row["next_timing_belt_change_km"] == body.nextTimingBeltChangeKm
        and row["labor_cost_cop"] == body.laborCostCop
        and row["deduct_inventory"] == body.deductInventory
        and row["parts_request_hash"] == parts_request_hash
    )


def _raise_vehicle_odometer(db: Connection, vehicle_id: int, mileage_km: int | None) -> None:
    if mileage_km is not None:
        db.execute(
            """
            UPDATE vehicles
            SET odometer_km = %s, odometer_updated_at = clock_timestamp()
            WHERE id = %s AND (odometer_km IS NULL OR odometer_km < %s)
            """,
            (mileage_km, vehicle_id, mileage_km),
        )


@router.post("/appointments/{appointment_id}/maintenance", status_code=201)
def create_maintenance(
    appointment_id: ResourceId, body: MaintenanceRequest, db: Database, owner: Owner,
) -> MaintenanceDto:
    _check_maintenance_mileage(body)
    parts_request_hash = _parts_request_hash(body)
    with db.transaction():
        appointment = _appointment(db, appointment_id, owner, lock=True)
        if appointment["status"] != "COMPLETED":
            raise HTTPException(409, "Termina la cita antes de registrar su mantenimiento.")
        previous = db.execute(
            MAINTENANCE_SELECT + " WHERE appointment_id = %s",
            (appointment_id,),
        ).fetchone()
        if previous is not None:
            if not _same_maintenance_details(previous, body, parts_request_hash):
                raise HTTPException(409, "Esta cita ya tiene un mantenimiento registrado.")
            return _maintenance_dto(previous, _maintenance_parts(db, [previous["id"]])[previous["id"]])

        # Both report entry points lock the vehicle before acquiring catalogue locks.
        vehicle_id = appointment["vehicle_id"]
        db.execute("SELECT id FROM vehicles WHERE id = %s FOR NO KEY UPDATE", (vehicle_id,))
        row = db.execute(
            f"""
            INSERT INTO maintenance_reports(
                appointment_id, vehicle_id, service_type, summary, mileage_km,
                next_oil_change_km, next_timing_belt_change_km, created_at, performed_at,
                labor_cost_cop, deduct_inventory, parts_request_hash
            )
            VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s)
            RETURNING {MAINTENANCE_FIELDS}
            """,
            (appointment_id, vehicle_id, appointment["service_type"], body.summary, body.mileageKm,
             body.nextOilChangeKm, body.nextTimingBeltChangeKm, datetime.now(UTC), appointment["finished_at"],
             body.laborCostCop, body.deductInventory, parts_request_hash),
        ).fetchone()
        parts = _save_maintenance_parts(db, row["id"], body)
        _raise_vehicle_odometer(db, vehicle_id, body.mileageKm)
        return _maintenance_dto(row, parts)


@router.post("/vehicles/{vehicle_id}/maintenance", status_code=201)
def create_walk_in_maintenance(
    vehicle_id: ResourceId, body: WalkInMaintenanceRequest, db: Database, owner: Owner,
) -> MaintenanceDto:
    _check_maintenance_mileage(body)
    parts_request_hash = _parts_request_hash(body)
    if body.serviceType not in SERVICES:
        raise HTTPException(422, "Selecciona un servicio válido.")
    now = datetime.now(UTC)
    performed_at = now if body.performedAtMillis is None else EPOCH + timedelta(milliseconds=body.performedAtMillis)
    if performed_at > now:
        raise HTTPException(422, "La fecha del mantenimiento no puede estar en el futuro.")
    with db.transaction():
        vehicle = db.execute("SELECT id FROM vehicles WHERE id = %s FOR NO KEY UPDATE", (vehicle_id,)).fetchone()
        if vehicle is None:
            raise HTTPException(404, "No se encontró el vehículo.")

        row = db.execute(
            f"""
            INSERT INTO maintenance_reports(
                request_id, vehicle_id, service_type, summary, mileage_km,
                next_oil_change_km, next_timing_belt_change_km, created_at, performed_at,
                labor_cost_cop, deduct_inventory, parts_request_hash
            )
            VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s)
            ON CONFLICT (request_id) DO NOTHING
            RETURNING {MAINTENANCE_FIELDS}
            """,
            (body.requestId, vehicle_id, body.serviceType, body.summary, body.mileageKm,
             body.nextOilChangeKm, body.nextTimingBeltChangeKm, now, performed_at,
             body.laborCostCop, body.deductInventory, parts_request_hash),
        ).fetchone()
        if row is None:
            previous = db.execute(MAINTENANCE_SELECT + " WHERE request_id = %s", (body.requestId,)).fetchone()
            expected_time = previous["created_at"] if body.performedAtMillis is None else performed_at
            if (
                previous["vehicle_id"] != vehicle_id
                or previous["service_type"] != body.serviceType
                or previous["performed_at"] != expected_time
                or not _same_maintenance_details(previous, body, parts_request_hash)
            ):
                raise HTTPException(409, "El identificador ya corresponde a otro informe de mantenimiento.")
            return _maintenance_dto(previous, _maintenance_parts(db, [previous["id"]])[previous["id"]])

        parts = _save_maintenance_parts(db, row["id"], body)
        _raise_vehicle_odometer(db, vehicle_id, body.mileageKm)
        return _maintenance_dto(row, parts)
