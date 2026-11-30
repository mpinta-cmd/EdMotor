import hashlib
import http.client
import json
import math
import os
import re
import unicodedata
from concurrent.futures import ThreadPoolExecutor, as_completed
from dataclasses import dataclass
from datetime import UTC, datetime, timedelta
from email.utils import parsedate_to_datetime
from io import BytesIO
from urllib.parse import urlencode

from fastapi import HTTPException
from PIL import Image

from .db import Database

USER_AGENT = "EdMotorMaps/1.0 (+https://github.com/mpinta-cmd/EdMotor)"
TILE_HOST = "tile.openstreetmap.org"
PHOTON_HOST = "photon.komoot.io"
EXACT_ZOOM = 17
LOCALITY_ZOOM = 14
TILE_SIDE = 256
SOURCE_WIDTH, SOURCE_HEIGHT = 512, 256
MAP_SIZE = (640, 320)
TILE_LIMIT = 512 * 1024
TILE_DEFAULT_FRESHNESS = timedelta(days=7)
ADDRESS_FRESHNESS = timedelta(days=30)
NO_MATCH_FRESHNESS = timedelta(days=1)
RETRY_DELAY = timedelta(seconds=60)
MAP_REFRESH_LOCK = 516_393_837
COORDINATE_PAIR = re.compile(r"\s*([+-]?\d+(?:\.\d+)?)\s*,\s*([+-]?\d+(?:\.\d+)?)\s*")
STREET_ALIASES = {
    "av": "avenida", "cl": "calle", "cra": "carrera", "cr": "carrera",
    "kr": "carrera", "dg": "diagonal", "diag": "diagonal", "tv": "transversal",
}
LOCALITY_FIELDS = ("city", "locality", "district", "county", "state", "country", "postcode")
SETTLEMENT_TAGS = ("city", "town", "village", "municipality")

type Point = tuple[float, float]
type TileKey = tuple[int, int, int]


class MapProviderUnavailable(Exception):
    pass


@dataclass(frozen=True)
class Location:
    point: Point
    accuracy: str = "exact"


@dataclass(frozen=True)
class Tile:
    png: bytes
    fresh_until: datetime
    etag: str | None
    last_modified: str | None
    cacheable: bool = True


def workshop_map(db: Database, address: str) -> tuple[bytes, Location, str]:
    address_hash = hashlib.sha256(address.encode("utf-8")).digest()
    row = _read_cache(db, address_hash)
    cached = _cached_preview(row)
    if cached is not None:
        return (*cached, address_hash.hex())
    if _fresh(row, "retry_after"):
        _temporarily_unavailable()

    failed = False
    with db.transaction():
        # There is one active workshop and one requested viewport. Recheck after locking
        # so simultaneous viewers across workers share a single provider refresh.
        db.execute("SELECT pg_advisory_xact_lock(%s)", (MAP_REFRESH_LOCK,))
        row = _read_cache(db, address_hash)
        cached = _cached_preview(row)
        if cached is not None:
            return (*cached, address_hash.hex())
        if _fresh(row, "retry_after"):
            _temporarily_unavailable()
        try:
            location, location_until = _cached_location(db, row, address, address_hash)
            if location is not None:
                png, tiles_until = _compose_map(db, location)
                now = datetime.now(UTC)
                fresh_until = min(location_until, tiles_until)
                if fresh_until > now:
                    db.execute(
                        """
                        UPDATE workshop_map_cache
                        SET preview_png = %s, preview_until = %s, retry_after = NULL
                        WHERE address_hash = %s
                        """,
                        (png, fresh_until, address_hash),
                    )
                return png, location, address_hash.hex()
        except MapProviderUnavailable:
            failed = True
            db.execute(
                """
                INSERT INTO workshop_map_cache (address_hash, retry_after) VALUES (%s, %s)
                ON CONFLICT (address_hash) DO UPDATE SET retry_after = EXCLUDED.retry_after
                """,
                (address_hash, datetime.now(UTC) + RETRY_DELAY),
            )
    if failed:
        _temporarily_unavailable()
    raise HTTPException(404, "No encontramos esa dirección o población en el mapa.")


def _temporarily_unavailable() -> None:
    raise HTTPException(
        503, "La vista previa del mapa no está disponible por el momento.",
        headers={"Retry-After": str(int(RETRY_DELAY.total_seconds()))},
    )


def _fresh(row: dict | None, key: str) -> bool:
    return row is not None and row[key] is not None and row[key] > datetime.now(UTC)


def _read_cache(db: Database, address_hash: bytes) -> dict | None:
    return db.execute(
        """
        SELECT latitude, longitude, accuracy, location_until, preview_png, preview_until, retry_after
        FROM workshop_map_cache WHERE address_hash = %s
        """,
        (address_hash,),
    ).fetchone()


def _cached_preview(row: dict | None) -> tuple[bytes, Location] | None:
    if row is not None and _fresh(row, "preview_until"):
        return row["preview_png"], Location((row["latitude"], row["longitude"]), row["accuracy"])
    return None


def _cached_location(
    db: Database, row: dict | None, address: str, address_hash: bytes,
) -> tuple[Location | None, datetime]:
    if row is not None and _fresh(row, "location_until"):
        location = None
        if row["latitude"] is not None:
            location = Location((row["latitude"], row["longitude"]), row["accuracy"])
        return location, row["location_until"]

    location = _locate(address)
    until = datetime.now(UTC) + (ADDRESS_FRESHNESS if location is not None else NO_MATCH_FRESHNESS)
    latitude, longitude = location.point if location is not None else (None, None)
    accuracy = location.accuracy if location is not None else "exact"
    db.execute(
        """
        INSERT INTO workshop_map_cache (address_hash, latitude, longitude, location_until, accuracy)
        VALUES (%s, %s, %s, %s, %s)
        ON CONFLICT (address_hash) DO UPDATE SET latitude = EXCLUDED.latitude,
            longitude = EXCLUDED.longitude, location_until = EXCLUDED.location_until,
            accuracy = EXCLUDED.accuracy, preview_png = NULL, preview_until = NULL, retry_after = NULL
        """,
        (address_hash, latitude, longitude, until, accuracy),
    )
    db.execute(
        """
        DELETE FROM workshop_map_cache WHERE address_hash != %s
          AND COALESCE(location_until, retry_after) < now() - interval '30 days'
        """,
        (address_hash,),
    )
    return location, until


def _point(latitude: float, longitude: float) -> Point | None:
    if -85.05 <= latitude <= 85.05 and -180 <= longitude <= 180:
        return round(latitude, 7), round(longitude, 7)
    return None


def _terms(value: object) -> tuple[str, ...]:
    if not isinstance(value, str):
        return ()
    plain = unicodedata.normalize("NFKD", value.casefold()).encode("ascii", "ignore").decode()
    plain = re.sub(r"\bbogota[\s,]+(?:d\.?\s*c\.?|distrito capital)\b", "bogota", plain)
    plain = re.sub(r"\b(\d+)\s+([a-z])\b", r"\1\2", plain)
    return tuple(STREET_ALIASES.get(term, term) for term in re.findall(r"[a-z0-9]+", plain))


def _exact_photon_point(feature: object, query: tuple[str, ...]) -> Point | None:
    if not isinstance(feature, dict):
        return None
    properties = feature.get("properties")
    if not isinstance(properties, dict):
        return None

    street, house = _terms(properties.get("street")), _terms(properties.get("housenumber"))
    if not street or not house:
        return None
    locality = {word for field in LOCALITY_FIELDS for word in _terms(properties.get(field))}
    nearby_places = [_terms(properties.get(field)) for field in ("city", "locality", "district", "county")]
    if _terms(properties.get("state")) == ("bogota",):
        nearby_places.append(("bogota",))
    valid_address = False
    for full_street in (street + house, house + street):
        tail = query[len(full_street):]
        matches_place = any(
            place and any(tail[offset:offset + len(place)] == place for offset in range(len(tail)))
            for place in nearby_places
        )
        if query[:len(full_street)] == full_street and matches_place and set(tail) <= locality:
            valid_address = True
            break
    if not valid_address:
        return None
    return _geometry_point(feature.get("geometry"))


def _locality_photon_candidate(feature: object, query: tuple[str, ...]) -> tuple[int, Point] | None:
    if not isinstance(feature, dict):
        return None
    properties = feature.get("properties")
    if not isinstance(properties, dict) or properties.get("type") != "city":
        return None

    # Prefer a mapped settlement over its administrative boundary. Neighborhoods,
    # hamlets and businesses can share the town's name and department.
    key, value = properties.get("osm_key"), properties.get("osm_value")
    if key == "place" and value in SETTLEMENT_TAGS:
        priority = 0
    elif key == "boundary" and value == "administrative":
        priority = 1
    else:
        return None

    name = _terms(properties.get("name"))
    if not name or query[:len(name)] != name:
        return None
    tail = query[len(name):]
    country = _terms(properties.get("country"))
    county, state = (_terms(properties.get(field)) for field in ("county", "state"))
    regions = (county, state, county + state)
    if not any(region and tail in (region, region + country) for region in regions):
        return None
    point = _geometry_point(feature.get("geometry"))
    return (priority, point) if point is not None else None


def _geometry_point(geometry: object) -> Point | None:
    if not isinstance(geometry, dict) or geometry.get("type") != "Point":
        return None
    coordinates = geometry.get("coordinates")
    if not isinstance(coordinates, list) or len(coordinates) != 2 or any(
        type(coordinate) not in (int, float) for coordinate in coordinates
    ):
        return None
    return _point(coordinates[1], coordinates[0])


def _locate(address: str) -> Location | None:
    coordinates = COORDINATE_PAIR.fullmatch(address)
    if coordinates:
        point = _point(float(coordinates[1]), float(coordinates[2]))
        return Location(point) if point is not None else None
    if os.environ.get("EDMOTOR_PHOTON_GEOCODING", "1") == "0":
        return None

    query = _terms(address)
    if len(query) < 2:
        return None
    house_search = any(term[0].isdigit() for term in query)
    layer = "house" if house_search else "city"
    path = "/api/?" + urlencode({"q": address, "limit": 5, "layer": layer, "dedupe": 0})
    status, _, body = _provider_get(PHOTON_HOST, path, {}, 128 * 1024)
    if status != 200:
        raise MapProviderUnavailable()
    try:
        result = json.loads(body)
    except (UnicodeError, ValueError) as error:
        raise MapProviderUnavailable() from error
    if not isinstance(result, dict) or not isinstance(result.get("features"), list):
        raise MapProviderUnavailable()
    features = result["features"][:5]
    if house_search:
        points = {point for feature in features if (point := _exact_photon_point(feature, query)) is not None}
        return Location(points.pop()) if len(points) == 1 else None

    candidates = {
        candidate for feature in features if (candidate := _locality_photon_candidate(feature, query)) is not None
    }
    if not candidates:
        return None
    priority = min(rank for rank, _ in candidates)
    points = {point for rank, point in candidates if rank == priority}
    return Location(points.pop(), "approximate") if len(points) == 1 else None


def _provider_get(host: str, path: str, headers: dict[str, str], limit: int) -> tuple[int, dict[str, str], bytes]:
    connection = http.client.HTTPSConnection(host, timeout=3.0)
    try:
        connection.request("GET", path, headers={"User-Agent": USER_AGENT, **headers})
        with connection.getresponse() as response:
            response_headers = {name.lower(): value for name, value in response.getheaders()}
            body = response.read(limit + 1) if response.status == 200 else b""
            if len(body) > limit:
                raise MapProviderUnavailable()
            return response.status, response_headers, body
    except (OSError, http.client.HTTPException) as error:
        raise MapProviderUnavailable() from error
    finally:
        connection.close()


def _tile_timing(headers: dict[str, str], now: datetime) -> tuple[datetime, bool]:
    cache_control = {directive.strip().lower() for directive in headers.get("cache-control", "").split(",")}
    if cache_control & {"no-store", "private"}:
        return now, False
    if "no-cache" in cache_control:
        return now, True
    freshness = dict(item.split("=", 1) for item in cache_control if "=" in item)
    max_age = freshness.get("s-maxage", freshness.get("max-age", "")).strip('"')
    age = headers.get("age", "0")
    if max_age.isdecimal() and len(max_age) <= 9 and age.isdecimal() and len(age) <= 9:
        return now + timedelta(seconds=max(0, int(max_age) - int(age))), True
    if expires := headers.get("expires"):
        try:
            return parsedate_to_datetime(expires).astimezone(UTC), True
        except (TypeError, ValueError, OverflowError):
            pass
    return now + TILE_DEFAULT_FRESHNESS, True


def _fetch_tile(key: TileKey, previous: Tile | None) -> Tile:
    headers = {}
    if previous is not None and previous.etag:
        headers["If-None-Match"] = previous.etag
    if previous is not None and previous.last_modified:
        headers["If-Modified-Since"] = previous.last_modified
    zoom, column, row = key
    status, response, png = _provider_get(TILE_HOST, f"/{zoom}/{column}/{row}.png", headers, TILE_LIMIT)
    fresh_until, cacheable = _tile_timing(response, datetime.now(UTC))
    if status == 304 and previous is not None:
        return Tile(
            previous.png, fresh_until, response.get("etag", previous.etag),
            response.get("last-modified", previous.last_modified), cacheable,
        )
    if status != 200 or response.get("content-type", "").split(";", 1)[0] != "image/png":
        raise MapProviderUnavailable()
    try:
        with Image.open(BytesIO(png), formats=["PNG"]) as image:
            if image.size != (TILE_SIDE, TILE_SIDE):
                raise MapProviderUnavailable()
            image.load()
    except (OSError, ValueError, Image.DecompressionBombError) as error:
        raise MapProviderUnavailable() from error
    return Tile(png, fresh_until, response.get("etag"), response.get("last-modified"), cacheable)


def _viewport_tiles(db: Database, keys: set[TileKey]) -> dict[TileKey, Tile]:
    now = datetime.now(UTC)
    tiles, stale = {}, {}
    for key in keys:
        row = db.execute(
            """
            SELECT png, fresh_until, etag, last_modified FROM workshop_map_tiles
            WHERE zoom = %s AND tile_x = %s AND tile_y = %s
            """,
            key,
        ).fetchone()
        tile = Tile(**row) if row is not None else None
        if tile is not None and tile.fresh_until > now:
            tiles[key] = tile
        else:
            stale[key] = tile
    if not stale:
        return tiles
    with ThreadPoolExecutor(max_workers=len(stale)) as pool:
        requests = {pool.submit(_fetch_tile, key, tile): key for key, tile in stale.items()}
        for future in as_completed(requests):
            key = requests[future]
            try:
                tile = future.result()
            except MapProviderUnavailable:
                continue
            tiles[key] = tile
            if not tile.cacheable:
                db.execute("DELETE FROM workshop_map_tiles WHERE zoom = %s AND tile_x = %s AND tile_y = %s", key)
                continue
            db.execute(
                """
                INSERT INTO workshop_map_tiles (zoom, tile_x, tile_y, png, fresh_until, etag, last_modified)
                VALUES (%s, %s, %s, %s, %s, %s, %s)
                ON CONFLICT (zoom, tile_x, tile_y) DO UPDATE SET png = EXCLUDED.png, fresh_until = EXCLUDED.fresh_until,
                    etag = EXCLUDED.etag, last_modified = EXCLUDED.last_modified
                """,
                (*key, tile.png, tile.fresh_until, tile.etag, tile.last_modified),
            )
    db.execute("DELETE FROM workshop_map_tiles WHERE fresh_until < now() - interval '30 days'")
    if len(tiles) != len(keys):
        raise MapProviderUnavailable()
    return tiles


def _compose_map(db: Database, location: Location) -> tuple[bytes, datetime]:
    latitude, longitude = location.point
    zoom = LOCALITY_ZOOM if location.accuracy == "approximate" else EXACT_ZOOM
    tile_count = 2 ** zoom
    world = tile_count * TILE_SIDE
    left = round((longitude + 180) / 360 * world - SOURCE_WIDTH / 2)
    top = round((1 - math.asinh(math.tan(math.radians(latitude))) / math.pi) * world / 2 - SOURCE_HEIGHT / 2)
    positions = [
        (col, row)
        for col in range(left // TILE_SIDE, (left + SOURCE_WIDTH - 1) // TILE_SIDE + 1)
        for row in range(top // TILE_SIDE, (top + SOURCE_HEIGHT - 1) // TILE_SIDE + 1)
    ]
    tiles = _viewport_tiles(db, {(zoom, col % tile_count, row) for col, row in positions})
    with Image.new("RGB", (SOURCE_WIDTH, SOURCE_HEIGHT)) as viewport:
        for col, row in positions:
            with Image.open(BytesIO(tiles[(zoom, col % tile_count, row)].png), formats=["PNG"]) as tile:
                viewport.paste(tile.convert("RGB"), (col * TILE_SIDE - left, row * TILE_SIDE - top))
        with viewport.resize(MAP_SIZE, Image.Resampling.LANCZOS) as resized, BytesIO() as output:
            resized.save(output, format="PNG", optimize=True)
            return output.getvalue(), min(tile.fresh_until for tile in tiles.values())
