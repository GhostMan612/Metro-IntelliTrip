#!/usr/bin/env python3
"""Generate the deterministic synthetic mini_gtfs.zip fixture (Plan S, audit M20).

20 stops, 2 routes, 5 trips:
- Route 901 "A" Blue Line (light rail, route_type 0), 10 stops 101..110,
  including overnight trip 1001 (23:45 -> 25:15) and frequency trip 1003.
- Route 5 bus (route_type 3), 10 stops 201..210, sharing the Downtown
  Transfer Hub with the Blue Line via a separate stop id (205) at the same
  coordinates, linked by transfers.txt rows.
- Services: S1 weekday, S2 Saturday, S3 added-only (calendar_dates ADDED on
  the 2026 DST transition Sundays 2026-03-08 and 2026-11-01, no calendar row).
- Holiday override: S1 REMOVED on 2026-07-03 (Friday, observed Independence Day).

Deterministic output: entries sorted, fixed 1980-01-01 timestamps, DEFLATE-9,
fixed unix mode bits, so re-running this script reproduces the zip byte-for-byte.

Run from the repo root: `python3 tools/generate_mini_gtfs.py` — it writes
`core/atlas-gtfs-static/src/jvmTest/resources/mini_gtfs.zip` in place.
"""
import zipfile
from pathlib import Path

OUT = (
    Path(__file__).resolve().parents[1]
    / "core/atlas-gtfs-static/src/jvmTest/resources/mini_gtfs.zip"
)
# When run from a scratch copy (no repo layout above it), fall back to the
# script's own directory so the zip still lands next to the generator.
if not OUT.parent.exists():
    OUT = Path(__file__).with_name("mini_gtfs.zip")

BLUE_STOPS = [
    ("101", "Northgate", 44.9800, -93.2600),
    ("102", "Elm Ave", 44.9750, -93.2610),
    ("103", "Central Library", 44.9700, -93.2620),
    ("104", "Nicollet Mall", 44.9650, -93.2630),
    ("105", "Downtown Transfer Hub", 44.9600, -93.2640),
    ("106", "Franklin Ave", 44.9550, -93.2650),
    ("107", "Lake St", 44.9500, -93.2660),
    ("108", "38th St", 44.9450, -93.2670),
    ("109", "46th St", 44.9400, -93.2680),
    ("110", "South Terminus", 44.9350, -93.2690),
]

BUS_STOPS = [
    ("201", "West End", 44.9600, -93.2900),
    ("202", "Lyndale Ave", 44.9600, -93.2850),
    ("203", "Hennepin Ave", 44.9600, -93.2800),
    ("204", "1st Ave", 44.9600, -93.2720),
    ("205", "Downtown Transfer Hub - Bus Bay", 44.9600, -93.2640),
    ("206", "3rd Ave", 44.9600, -93.2560),
    ("207", "Portland Ave", 44.9600, -93.2480),
    ("208", "Park Ave", 44.9600, -93.2400),
    ("209", "Chicago Ave", 44.9600, -93.2320),
    ("210", "East End", 44.9600, -93.2240),
]


def fmt_time(total_minutes: int) -> str:
    h, m = divmod(total_minutes, 60)
    return f"{h:02d}:{m:02d}:00"


def stop_time_rows(trip_id: str, stop_ids, start_minutes: int, step_minutes: int) -> list[str]:
    rows = []
    for i, stop_id in enumerate(stop_ids):
        t = fmt_time(start_minutes + i * step_minutes)
        rows.append(f"{trip_id},{t},{t},{stop_id},{i + 1}")
    return rows


FILES = {}

FILES["agency.txt"] = (
    "agency_id,agency_name,agency_url,agency_timezone\n"
    "1,Metro Transit,https://www.metrotransit.org,America/Chicago\n"
)

FILES["routes.txt"] = (
    "route_id,agency_id,route_short_name,route_long_name,route_type\n"
    "901,1,A,Blue Line,0\n"
    "5,1,5,Chicago Ave,3\n"
)

stops_lines = ["stop_id,stop_name,stop_lat,stop_lon"]
for sid, name, lat, lon in BLUE_STOPS + BUS_STOPS:
    stops_lines.append(f"{sid},{name},{lat:.4f},{lon:.4f}")
FILES["stops.txt"] = "\n".join(stops_lines) + "\n"

FILES["trips.txt"] = (
    "route_id,service_id,trip_id,trip_headsign,direction_id,shape_id\n"
    "901,S1,1001,Southbound,1,SH1\n"
    "901,S1,1002,Southbound,1,SH1\n"
    "901,S1,1003,Southbound,1,SH1\n"
    "5,S2,2001,Eastbound,0,SH2\n"
    "5,S1,2002,Eastbound,0,SH2\n"
)

blue_ids = [s[0] for s in BLUE_STOPS]
bus_ids = [s[0] for s in BUS_STOPS]
st_lines = ["trip_id,arrival_time,departure_time,stop_id,stop_sequence"]
# 1001: overnight, 23:45 -> 25:15 (10-min headways, mirrors GtfsFixtures.minimalFeed).
st_lines += stop_time_rows("1001", blue_ids, 23 * 60 + 45, 10)
# 1002: midday, 12:00 -> 12:45.
st_lines += stop_time_rows("1002", blue_ids, 12 * 60, 5)
# 1003: frequency-based representative run, 06:00 -> 06:45.
st_lines += stop_time_rows("1003", blue_ids, 6 * 60, 5)
# 2001: Saturday, 10:00 -> 10:45.
st_lines += stop_time_rows("2001", bus_ids, 10 * 60, 5)
# 2002: weekday midday, 12:30 -> 13:15.
st_lines += stop_time_rows("2002", bus_ids, 12 * 60 + 30, 5)
FILES["stop_times.txt"] = "\n".join(st_lines) + "\n"

FILES["calendar.txt"] = (
    "service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date\n"
    "S1,1,1,1,1,1,0,0,20260101,20261231\n"
    "S2,0,0,0,0,0,1,0,20260101,20261231\n"
)

FILES["calendar_dates.txt"] = (
    "service_id,date,exception_type\n"
    "S1,20260703,2\n"
    "S3,20260308,1\n"
    "S3,20261101,1\n"
)

shape_lines = ["shape_id,shape_pt_lat,shape_pt_lon,shape_pt_sequence"]
for i, (_, _, lat, lon) in enumerate(BLUE_STOPS, start=1):
    shape_lines.append(f"SH1,{lat:.4f},{lon:.4f},{i}")
for i, (_, _, lat, lon) in enumerate(BUS_STOPS, start=1):
    shape_lines.append(f"SH2,{lat:.4f},{lon:.4f},{i}")
FILES["shapes.txt"] = "\n".join(shape_lines) + "\n"

FILES["frequencies.txt"] = (
    "trip_id,start_time,end_time,headway_secs,exact_times\n"
    "1003,06:00:00,09:00:00,900,0\n"
)

FILES["transfers.txt"] = (
    "from_stop_id,to_stop_id,transfer_type,min_transfer_time\n"
    "105,205,2,120\n"
    "205,105,0,120\n"
)

FILES["feed_info.txt"] = (
    "feed_publisher_name,feed_publisher_url,feed_lang,feed_start_date,feed_end_date,feed_version\n"
    "Metro Transit,https://www.metrotransit.org,en,20260101,20261231,mini-1\n"
)

assert len(BLUE_STOPS) + len(BUS_STOPS) == 20, "fixture must have exactly 20 stops"
assert len(st_lines) - 1 == 50, "fixture must have exactly 50 stop_times rows"

with zipfile.ZipFile(OUT, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as z:
    for name in sorted(FILES):
        info = zipfile.ZipInfo(name, date_time=(1980, 1, 1, 0, 0, 0))
        info.compress_type = zipfile.ZIP_DEFLATED
        info.create_system = 3  # Unix
        info.external_attr = 0o644 << 16
        z.writestr(info, FILES[name])

print(f"wrote {OUT} ({OUT.stat().st_size} bytes, {len(FILES)} entries)")
