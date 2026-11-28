"""Transactional notification stream, scoped to the authenticated recipient."""

from typing import Annotated, Literal

from fastapi import APIRouter, Depends, Query, Response
from pydantic import BaseModel

from .auth import WORKSHOP, Db, User, require_user
from .db import Database


router = APIRouter(tags=["notificaciones"])
Actor = Annotated[User, Depends(require_user)]
NotificationKind = Literal[
    "APPOINTMENT_REQUESTED", "APPOINTMENT_ACCEPTED", "APPOINTMENT_REJECTED",
    "ORDER_REQUESTED", "ORDER_ACCEPTED", "ORDER_REJECTED", "ORDER_READY",
]
OwnerNotificationKind = Literal["APPOINTMENT_REQUESTED", "ORDER_REQUESTED"]


class NotificationDto(BaseModel):
    id: int
    kind: NotificationKind
    targetId: int
    clientName: str | None
    createdAtMillis: int


def publish_notification(
    db: Database, recipient_id: int, kind: NotificationKind, target_id: int, *,
    revision: int = 1, client_name: str | None = None,
) -> None:
    # Reserve negative advisory keys for recipients. Allocate IDs only after the
    # earlier writer for this recipient commits, so a cursor cannot skip an event.
    db.execute("SELECT pg_advisory_xact_lock(%s::bigint)", (-recipient_id,))
    db.execute(
        """INSERT INTO notification_events (recipient_id, kind, target_id, revision, client_name)
           VALUES (%s, %s, %s, %s, %s)
           ON CONFLICT (recipient_id, kind, target_id, revision) DO NOTHING""",
        (recipient_id, kind, target_id, revision, client_name),
    )


def notify_workshop(
    db: Database, kind: OwnerNotificationKind, target_id: int, client_name: str, *, revision: int = 1,
) -> None:
    owner = db.execute("SELECT id FROM users WHERE role = %s", (WORKSHOP,)).fetchone()
    if owner is not None:
        publish_notification(db, owner["id"], kind, target_id, revision=revision, client_name=client_name)


@router.get("/notifications")
def list_notifications(
    db: Db, user: Actor, response: Response,
    after: Annotated[int, Query(ge=0, le=2**63 - 1)] = 0,
    limit: Annotated[int, Query(ge=1, le=100)] = 100,
) -> list[NotificationDto]:
    response.headers["Cache-Control"] = "no-store"
    events = db.execute(
        """SELECT id, kind, target_id, client_name, floor(extract(epoch FROM created_at) * 1000)::bigint AS created_ms
           FROM notification_events
           WHERE recipient_id = %s AND id > %s
           ORDER BY id LIMIT %s""",
        (user["id"], after, limit),
    ).fetchall()
    return [
        NotificationDto(
            id=event["id"], kind=event["kind"], targetId=event["target_id"],
            clientName=event["client_name"], createdAtMillis=event["created_ms"],
        )
        for event in events
    ]
