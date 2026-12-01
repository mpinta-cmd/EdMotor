ALTER TABLE maintenance_reports
    ADD COLUMN vehicle_id bigint REFERENCES vehicles(id) ON DELETE RESTRICT,
    ADD COLUMN service_type text,
    ADD COLUMN performed_at timestamptz,
    ADD COLUMN request_id uuid UNIQUE;

UPDATE maintenance_reports m
SET vehicle_id = a.vehicle_id,
    service_type = a.service_type,
    performed_at = COALESCE(a.finished_at, m.created_at)
FROM appointments a
WHERE a.id = m.appointment_id;

ALTER TABLE appointments
    ADD CONSTRAINT appointments_id_vehicle_unique UNIQUE (id, vehicle_id);

ALTER TABLE maintenance_reports
    ALTER COLUMN appointment_id DROP NOT NULL,
    ALTER COLUMN vehicle_id SET NOT NULL,
    ALTER COLUMN service_type SET NOT NULL,
    ALTER COLUMN performed_at SET NOT NULL,
    ADD CONSTRAINT maintenance_reports_service_name CHECK (length(service_type) BETWEEN 1 AND 80),
    ADD CONSTRAINT maintenance_reports_source CHECK ((appointment_id IS NULL) = (request_id IS NOT NULL)),
    ADD CONSTRAINT maintenance_reports_appointment_vehicle
        FOREIGN KEY (appointment_id, vehicle_id) REFERENCES appointments(id, vehicle_id) ON DELETE RESTRICT;

CREATE INDEX maintenance_reports_by_vehicle ON maintenance_reports(vehicle_id, created_at DESC, id DESC);
