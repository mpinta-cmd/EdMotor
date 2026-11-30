CREATE TABLE workshop_map_cache (
    address_hash bytea PRIMARY KEY CHECK (octet_length(address_hash) = 32),
    latitude double precision CHECK (latitude BETWEEN -85.05 AND 85.05),
    longitude double precision CHECK (longitude BETWEEN -180 AND 180),
    location_until timestamptz,
    preview_png bytea CHECK (octet_length(preview_png) BETWEEN 1 AND 1048576),
    preview_until timestamptz,
    retry_after timestamptz,
    CHECK ((latitude IS NULL) = (longitude IS NULL)),
    CHECK ((preview_png IS NULL) = (preview_until IS NULL))
);

CREATE TABLE workshop_map_tiles (
    tile_x integer NOT NULL CHECK (tile_x BETWEEN 0 AND 131071),
    tile_y integer NOT NULL CHECK (tile_y BETWEEN 0 AND 131071),
    png bytea NOT NULL CHECK (octet_length(png) BETWEEN 1 AND 524288),
    fresh_until timestamptz NOT NULL,
    etag text,
    last_modified text,
    PRIMARY KEY (tile_x, tile_y)
);
