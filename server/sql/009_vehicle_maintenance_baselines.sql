CREATE TABLE vehicle_maintenance_baselines (
    vehicle_id bigint NOT NULL REFERENCES vehicles(id) ON DELETE CASCADE,
    service text NOT NULL CHECK (service IN ('OIL', 'TIMING_BELT')),
    last_mileage_km integer NOT NULL CHECK (last_mileage_km >= 0),
    next_mileage_km integer NOT NULL CHECK (next_mileage_km > last_mileage_km),
    updated_at timestamptz NOT NULL,
    PRIMARY KEY (vehicle_id, service)
);
