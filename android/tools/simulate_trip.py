#!/usr/bin/env python3
"""Moves the Android emulator's GPS along a RainRoute route, for demo videos.

It asks the route server (the one in android/secrets.properties) for routes between two
places, lists them, and then feeds the emulator one position a second along the chosen
route's path with `adb emu geo fix`. The app follows it like a real trip.

    python3 android/tools/simulate_trip.py                   # list the routes, then travel route 0
    python3 android/tools/simulate_trip.py --route 5511      # pick the route whose steps mention 5511
    python3 android/tools/simulate_trip.py --speed 4         # slower than the default 6x

Before the trip starts it puts the emulator at the start and waits for Enter, so you can
search and press start in the app first. Ctrl+C stops.

Speed: the app only matches a position up to about 250 m + 35 m/s beyond the last one it
matched, and it asks for a position every 3 s. Faster than about 100 m/s on the ground and
it loses track, so the ground speed is capped at --max-mps (60 by default) whatever --speed says.
"""
import argparse
import json
import math
import os
import subprocess
import sys
import time
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ADB = os.path.expanduser("~/Library/Android/sdk/platform-tools/adb")

START = ("잠실광역환승센터", 37.51331096466075, 127.10034186620179)
END = ("중앙대학교 서울캠퍼스 후문", 37.5049202595248, 126.954064506402)


def secrets():
    values = {}
    with open(os.path.join(ROOT, "secrets.properties"), encoding="utf-8") as f:
        for line in f:
            if "=" in line and not line.lstrip().startswith("#"):
                k, v = line.split("=", 1)
                values[k.strip()] = v.strip()
    return values.get("RAINROUTE_BACKEND_URL") or "http://localhost:8082", values.get("RAINROUTE_API_KEY", "")


def fetch_routes(avoidance):
    url, key = secrets()
    body = json.dumps({
        "origin": START[0], "destination": END[0], "rain_avoidance": avoidance,
        "origin_point": {"lat": START[1], "lon": START[2]},
        "destination_point": {"lat": END[1], "lon": END[2]},
    }).encode()
    request = urllib.request.Request(url.rstrip("/") + "/api/mad/routes", data=body, headers={
        "Content-Type": "application/json", "Accept": "application/json", "X-RainRoute-Key": key, "User-Agent": "RainRoute-demo-trip/1.0"})
    with urllib.request.urlopen(request, timeout=60) as response:
        return json.load(response)["routes"]


def distance(a, b):
    la1, la2 = math.radians(a[0]), math.radians(b[0])
    dl = math.radians(b[1] - a[1])
    h = math.sin((la2 - la1) / 2) ** 2 + math.cos(la1) * math.cos(la2) * math.sin(dl / 2) ** 2
    return 2 * 6371000 * math.asin(math.sqrt(h))


def stretches(route):
    """(from, to, seconds, step description) pieces, timed like the app's RouteLine."""
    out, last = [], None
    for step in route["segments"]:
        path = [(p["lat"], p["lon"]) for p in step["path"]]
        seconds = step.get("duration_seconds") or step["minutes"] * 60
        lengths = [distance(a, b) for a, b in zip(path, path[1:])]
        total = sum(lengths)
        if total <= 0:
            at = path[0] if path else last
            if at and seconds > 0:
                out.append((at, at, seconds, step["description"]))
            last = at or last
            continue
        for (a, b), part in zip(zip(path, path[1:]), lengths):
            if part > 0:
                out.append((a, b, seconds * part / total, step["description"]))
        last = path[-1]
    return out


def geo_fix(point):
    # The emulator console takes longitude first.
    subprocess.run([ADB, "emu", "geo", "fix", f"{point[1]:.7f}", f"{point[0]:.7f}"],
                   check=True, stdout=subprocess.DEVNULL)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--route", default="0", help="route number from the list, or text in its steps (e.g. 5511, 7호선)")
    parser.add_argument("--speed", type=float, default=6.0, help="times faster than the plan (default 6)")
    parser.add_argument("--max-mps", type=float, default=60.0, help="ground speed cap in m/s (default 60)")
    parser.add_argument("--avoidance", default="MEDIUM", help="rain_avoidance sent to the server (default MEDIUM)")
    parser.add_argument("--no-wait", action="store_true", help="start moving at once")
    args = parser.parse_args()

    routes = fetch_routes(args.avoidance)
    for i, r in enumerate(routes):
        steps = " / ".join(s["description"].split(" (")[0] for s in r["segments"] if s["type"] in ("SUBWAY", "BUS"))
        print(f"  [{i}] {r['name']}, {r['total_minutes']} min: {steps}")
    if args.route.isdigit():
        route = routes[int(args.route)]
    else:
        matches = [r for r in routes if any(args.route in s["description"] for s in r["segments"])]
        if not matches:
            sys.exit(f"No route mentions {args.route!r}.")
        route = matches[0]
    pieces = stretches(route)
    if not pieces:
        sys.exit("That route has no path to follow.")

    start = pieces[0][0]
    geo_fix(start)
    print(f"\nEmulator placed at {START[0]}. Route: {route['name']}, {route['total_minutes']} min.")
    if not args.no_wait:
        input("Search in the app, start the trip, then press Enter here to start moving... ")

    step, began = None, time.monotonic()
    try:
        for a, b, seconds, description in pieces:
            if description != step:
                step = description
                print(f"  {time.monotonic() - began:5.0f}s  {description}")
            length = distance(a, b)
            # Real seconds for this piece: the plan sped up, but never faster than the cap.
            real = max(seconds / args.speed, length / args.max_mps)
            ticks = max(1, math.ceil(real))
            for t in range(1, ticks + 1):
                share = t / ticks
                geo_fix((a[0] + (b[0] - a[0]) * share, a[1] + (b[1] - a[1]) * share))
                time.sleep(real / ticks)
        print(f"Arrived after {time.monotonic() - began:.0f}s. The emulator stays at the destination.")
    except KeyboardInterrupt:
        print("\nStopped. The emulator stays where it was.")


if __name__ == "__main__":
    main()
