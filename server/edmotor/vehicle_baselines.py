"""Kilometraje de mantenimiento preventivo registrado por el cliente."""

from typing import Literal

from fastapi import APIRouter, HTTPException
from pydantic import BaseModel

from .workshop import (
    Actor, Database, OdometerKm, ResourceId, VehicleDto, WorkshopRequest,
    _client_scope, _millis, _require_client, _vehicle_dto,
)

router = APIRouter(tags=["workshop"])
PreventiveService = Literal["OIL", "TIMING_BELT"]


class BaselineRequest(WorkshopRequest):
    currentMileageKm: OdometerKm
    lastMileageKm: OdometerKm
    nextMileageKm: OdometerKm


class BaselineDto(BaseModel):
    vehicleId: int
    service: PreventiveService
    lastMileageKm: int
    nextMileageKm: int
    updatedAtMillis: int


class BaselineResult(BaseModel):
    vehicle: VehicleDto
    baseline: BaselineDto


def _baseline_dto(row: dict) -> BaselineDto:
    return BaselineDto(
        vehicleId=row["vehicle_id"], service=row["service"],
        lastMileageKm=row["last_mileage_km"], nextMileageKm=row["next_mileage_km"],
        updatedAtMillis=_millis(row["updated_at"]),
    )


@router.get("/maintenance/baselines")
def list_maintenance_baselines(db: Database, user: Actor) -> list[BaselineDto]:
    client_id = _client_scope(user)
    rows = db.execute(
        """
        SELECT b.vehicle_id, b.service, b.last_mileage_km, b.next_mileage_km, b.updated_at
        FROM vehicle_maintenance_baselines b JOIN vehicles v ON v.id = b.vehicle_id
        WHERE (%s::bigint IS NULL OR v.client_id = %s)
        ORDER BY b.vehicle_id, b.service
        """,
        (client_id, client_id),
    ).fetchall()
    return [_baseline_dto(row) for row in rows]


@router.put("/vehicles/{vehicle_id}/maintenance-baselines/{service}")
def save_maintenance_baseline(
    vehicle_id: ResourceId, service: PreventiveService, body: BaselineRequest, db: Database, user: Actor,
) -> BaselineResult:
    _require_client(user)
    if body.currentMileageKm < body.lastMileageKm:
        raise HTTPException(422, "El kilometraje actual debe ser igual o posterior al del último cambio.")
    if body.nextMileageKm <= body.lastMileageKm:
        raise HTTPException(422, "El próximo cambio debe quedar después del último.")

    with db.transaction():
        vehicle = db.execute(
            """
            UPDATE vehicles SET odometer_km = %s, odometer_updated_at = clock_timestamp()
            WHERE id = %s AND client_id = %s
            RETURNING id, client_id, brand, model, year, plate, odometer_km, odometer_updated_at
            """,
            (body.currentMileageKm, vehicle_id, user["id"]),
        ).fetchone()
        if vehicle is None:
            raise HTTPException(404, "No se encontró el vehículo en tu garaje.")
        baseline = db.execute(
            """
            INSERT INTO vehicle_maintenance_baselines
                (vehicle_id, service, last_mileage_km, next_mileage_km, updated_at)
            VALUES (%s, %s, %s, %s, %s)
            ON CONFLICT (vehicle_id, service) DO UPDATE SET
                last_mileage_km = EXCLUDED.last_mileage_km,
                next_mileage_km = EXCLUDED.next_mileage_km,
                updated_at = EXCLUDED.updated_at
            RETURNING vehicle_id, service, last_mileage_km, next_mileage_km, updated_at
            """,
            (vehicle_id, service, body.lastMileageKm, body.nextMileageKm, vehicle["odometer_updated_at"]),
        ).fetchone()
    return BaselineResult(
        vehicle=_vehicle_dto({**vehicle, "client_name": user["display_name"]}),
        baseline=_baseline_dto(baseline),
    )
