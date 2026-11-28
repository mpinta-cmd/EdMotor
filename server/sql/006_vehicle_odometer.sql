ALTER TABLE vehicles
    ADD COLUMN odometer_km integer CHECK (odometer_km >= 0),
    ADD COLUMN odometer_updated_at timestamptz,
    ADD CONSTRAINT vehicles_odometer_reading CHECK (
        (odometer_km IS NULL) = (odometer_updated_at IS NULL)
    );

ALTER TABLE maintenance_reports
    ADD COLUMN next_oil_change_km integer,
    ADD COLUMN next_timing_belt_change_km integer,
    ADD CONSTRAINT maintenance_reports_next_service CHECK (
        (next_oil_change_km IS NULL OR (mileage_km IS NOT NULL AND next_oil_change_km > mileage_km))
        AND (next_timing_belt_change_km IS NULL OR (
            mileage_km IS NOT NULL AND next_timing_belt_change_km > mileage_km
        ))
    );
