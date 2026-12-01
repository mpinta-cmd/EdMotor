CREATE TABLE notification_events (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    recipient_id bigint NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    kind text NOT NULL CHECK (kind IN (
        'APPOINTMENT_REQUESTED', 'APPOINTMENT_ACCEPTED', 'APPOINTMENT_REJECTED',
        'ORDER_REQUESTED', 'ORDER_ACCEPTED', 'ORDER_REJECTED', 'ORDER_READY'
    )),
    target_id bigint NOT NULL CHECK (target_id > 0),
    revision bigint NOT NULL CHECK (revision > 0),
    client_name text CHECK (length(client_name) BETWEEN 2 AND 50),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    UNIQUE (recipient_id, kind, target_id, revision),
    CHECK ((kind IN ('APPOINTMENT_REQUESTED', 'ORDER_REQUESTED')) = (client_name IS NOT NULL))
);

CREATE INDEX notification_events_by_recipient ON notification_events (recipient_id, id);
