ALTER TABLE workshop_map_cache
    ADD COLUMN accuracy text NOT NULL DEFAULT 'exact' CHECK (accuracy IN ('exact', 'approximate'));

-- Existing previews describe precise addresses. Retry prior no-match addresses
-- once, since they may now resolve to a town.
UPDATE workshop_map_cache
SET location_until = now(), retry_after = NULL
WHERE latitude IS NULL AND location_until > now();

ALTER TABLE workshop_map_tiles
    ADD COLUMN zoom smallint NOT NULL DEFAULT 17 CHECK (zoom IN (14, 17)),
    DROP CONSTRAINT workshop_map_tiles_pkey,
    ADD PRIMARY KEY (zoom, tile_x, tile_y);
