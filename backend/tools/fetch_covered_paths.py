#!/usr/bin/env python3
"""Downloads covered walkways from OpenStreetMap for the app's area and writes them
to src/main/resources/covered_paths_osm.txt.

Run it again to refresh the data:  python3 tools/fetch_covered_paths.py
Only the Python standard library is needed. If Python cannot check the server's
certificate (common with the python.org installer on macOS), download the answer
with curl instead and pass the file:
    python3 tools/fetch_covered_paths.py --query > query.txt
    curl --data-urlencode data@query.txt https://overpass-api.de/api/interpreter -o osm.json
    python3 tools/fetch_covered_paths.py --from osm.json

What counts as covered (only on ways people walk on, never on roads for cars):
  covered=yes / arcade / colonnade   a roof over the walkway
  tunnel=building_passage            a passage through a building
  indoor=yes, highway=corridor       walking inside a building

Only ways at street level are kept, and none whose name puts it on the 2nd floor or higher. The server matches them by position, and a street
often runs right above an underground passage or mall, so a walk on the street would
look covered. Kakao already says when a walk goes underground ("지하보도 이용"), and the
server reads that from the route instead.

The data is (c) OpenStreetMap contributors, under the ODbL. The app shows this.
"""
import json
import math
import re
import sys
import urllib.parse
import urllib.request
from datetime import date
from pathlib import Path

# The area the radar grid covers (see seoul_grid.csv): south, west, north, east.
AREA = (37.35, 126.70, 37.75, 127.25)
WALKWAYS = "^(footway|pedestrian|steps|path|corridor)$"
OUTPUT = Path(__file__).resolve().parent.parent / "src/main/resources/covered_paths_osm.txt"
OVERPASS = "https://overpass-api.de/api/interpreter"
UPPER_FLOOR = re.compile(r"(?<![0-9])([2-9]|[1-9][0-9]+)\s*(층|[Ff](?![A-Za-z]))")


def query(area):
    box = ",".join(str(v) for v in area)
    return f"""[out:json][timeout:180];
(
  way["highway"~"{WALKWAYS}"]["covered"~"^(yes|arcade|colonnade)$"]({box});
  way["highway"~"{WALKWAYS}"]["tunnel"="building_passage"]({box});
  way["highway"~"{WALKWAYS}"]["indoor"="yes"]({box});
  way["highway"="corridor"]({box});
);
out tags geom;"""


def floors(tags):
    """The floor numbers in the level and layer tags."""
    numbers = []
    for key in ("level", "layer"):
        for part in tags.get(key, "").replace(",", ";").split(";"):
            try:
                numbers.append(float(part))
            except ValueError:
                pass
    return numbers


def street_level(tags):
    """True only for ways at street level. Left out: anything tagged underground, a
    name with 지하 (underground), a floor below or above the ground floor, and a
    corridor that is not known to be on the ground floor."""
    if tags.get("location") == "underground" or tags.get("tunnel") in ("yes", "culvert"):
        return False
    if "지하" in tags.get("name", ""):
        return False
    # A name that says 2층 or higher ("평화시장 2층 3층 연결 통로", "4층 통로", "3F") is an
    # upper-floor walkway, even when its tags say otherwise: the layer tag is not a floor.
    # The server applies the same rule (isUpperFloorName in Cover.kt).
    if UPPER_FLOOR.search(tags.get("name", "")):
        return False
    # The ground floor is tagged as level 0 or 1 (1층) in Korean maps. Anything lower is
    # under the street, anything higher is out of reach from it.
    numbers = floors(tags)
    if any(n < 0 or n > 1 for n in numbers):
        return False
    # A corridor counts only when it is known to be on the ground floor.
    if kind(tags) == "indoor" and not numbers:
        return False
    return True


def kind(tags):
    if tags.get("tunnel") == "building_passage":
        return "passage"
    if tags.get("covered") in ("yes", "arcade", "colonnade"):
        return "roof"
    return "indoor"


def length(points):
    total = 0.0
    for (lat1, lon1), (lat2, lon2) in zip(points, points[1:]):
        dy = (lat2 - lat1) * 111195
        dx = (lon2 - lon1) * 111195 * math.cos(math.radians(lat1))
        total += math.hypot(dx, dy)
    return total


def download():
    body = urllib.parse.urlencode({"data": query(AREA)}).encode()
    request = urllib.request.Request(OVERPASS, data=body, headers={"User-Agent": "rainroute-covered-paths/1.0"})
    with urllib.request.urlopen(request, timeout=240) as response:
        return json.load(response)


def main():
    if "--query" in sys.argv:
        print(query(AREA))
        return 0
    if "--from" in sys.argv:
        with open(sys.argv[sys.argv.index("--from") + 1], encoding="utf-8") as file:
            elements = json.load(file)["elements"]
    else:
        elements = download()["elements"]

    lines = []
    for way in elements:
        if way.get("type") != "way":
            continue
        tags = way.get("tags", {})
        points = [(p["lat"], p["lon"]) for p in way.get("geometry", [])]
        if not street_level(tags) or len(points) < 2 or length(points) < 5:
            continue
        # The name is shown to the user, so the separators of this format are left out.
        name = tags.get("name", "").replace("|", " ").replace(";", " ").strip()
        coords = ";".join(f"{lat:.6f},{lon:.6f}" for lat, lon in points)
        lines.append(f"{kind(tags)}|{name}|{coords}")

    header = [
        "# Covered walkways from OpenStreetMap. Made by tools/fetch_covered_paths.py, do not edit by hand.",
        f"# Downloaded {date.today().isoformat()}. Data (c) OpenStreetMap contributors, ODbL 1.0.",
        "# One way per line: kind|name|lat,lon;lat,lon;...",
        "# kind is roof, passage or indoor; the name may be empty.",
    ]
    OUTPUT.write_text("\n".join(header + sorted(lines)) + "\n", encoding="utf-8")
    total = sum(length([tuple(map(float, p.split(","))) for p in l.split("|", 2)[2].split(";")]) for l in lines)
    print(f"{len(lines)} covered ways, {total / 1000:.1f} km, written to {OUTPUT}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
