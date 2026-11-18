# RainRoute

RainRoute is an Android app that finds public-transit and walking routes in Seoul and ranks them by how much rain you will walk in. It takes the routes from Kakao and estimates the rain on each one from Korea Meteorological Administration (KMA, 기상청) radar.

It is a team project for the mobile app development course (모바일앱개발). The app works like the Naver Map phone app: the map fills the screen, the functions are buttons on top of it, and an account is optional. All text in the app is Korean.

## What it does

- **Route search**: "출발지" and "도착지" with place suggestions while typing, and a departure time up to six days ahead ("지금 출발" for now).
- **Results**: up to three transit routes and the walking route. Each shows the travel time, the minutes in the rain and how heavy it gets in KMA's words (e.g. "비 6분(약한 비)"), the fare and the transfers.
- **Ranking by rain**: routes are ordered by travel time plus a weight times the route's rain score. The weight comes from the "비를 얼마나 피하고 싶나요?" slider on the profile page, from "빠른 경로 우선" to "비 피하기 우선". Moving the slider re-sorts the routes already found.
- **Route detail**: the steps (walks shown as one step with the total distance), the rain on each step, and the route drawn on the map in colour by mode, with rainy walks in red.
- **Covered walkways**: walks underground (from Kakao) and along mapped arcades and building passages (from OpenStreetMap) count as dry.
- **Indoor shortcuts**: a route through a building is only offered when the building is open at that time (mock data only for now).
- **Account (optional)**: save, rename and delete routes, and keep the rain setting. Demo account: `demo` / `1234`.

[FEATURES.md](FEATURES.md) describes every function in detail.

## How the rain is estimated

1. The app downloads the two latest KMA radar composites (500 m grid, 5 minutes apart) and estimates how the rain is moving between them.
2. It follows each route minute by minute and moves the observed rain forward to the time the traveller gets there. This works up to about two hours ahead.
3. Only time outdoors counts: walking and waiting at bus stops. Rides, stations, underground walks and covered walkways are dry.
4. Each outdoor minute adds the rain rate there, and heavy rain counts more than its share, so five minutes in a downpour weigh more than ten minutes of drizzle.

Missing radar data is never treated as dry. Such a route shows "비 정보 없음" and is listed after the others. The rain is an experimental estimate, not an official forecast.

## Getting started

You need:

- Android Studio recent enough for Android Gradle Plugin 9.4 (the Gradle 9.6 wrapper is included).
- A phone or emulator with Android 14 (API 34) or later on an **ARM** processor. The Kakao Maps SDK has no x86 libraries; the standard emulator images on Apple-silicon Macs are ARM.
- Three API keys:

| Key | Where to get it | Used for |
|---|---|---|
| `KAKAO_REST_API_KEY` | An app on [Kakao Developers](https://developers.kakao.com) | Place search, walking and transit routes |
| `KAKAO_NATIVE_APP_KEY` | The same Kakao app | The map |
| `KMA_API_KEY` | [KMA APIHub](https://apihub.kma.go.kr), with an approved application (활용신청) for the radar composite `nph-rdr_cmp1_api` | Radar |

In the Kakao console, register the Android platform with the package name `com.example.rainroute` and the key hash of your signing key, and switch on the Kakao Map product.

Then:

```sh
cp secrets.example.properties secrets.properties   # and fill in the three keys
./gradlew :app:installDebug                         # or Run 'app' in Android Studio
```

`secrets.properties` is git-ignored. The keys can also be given as environment variables with the same names. Without keys the app still builds, and the map and the search say which key is missing.

For a command-line build on macOS, use Android Studio's JDK if the `java` on your PATH is old:

```sh
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
```

To try the app without any keys, replace `LiveRainRouteRepository(...)` in `MainActivity.kt` with `FakeRainRouteRepository()`. It gives mock routes between any two places, but no map.

## Tests

```sh
./gradlew :app:testDebugUnitTest           # unit tests: rain engine, covered walkways, route steps, ranking
./gradlew :app:connectedDebugAndroidTest   # UI tests on a connected device or emulator
```

The UI tests use the mock data and need no API keys.

## Project structure

```
app/src/main/java/com/example/rainroute/
├── MainActivity.kt, RainRouteApp.kt   app state and navigation
├── ui/                                screens (search, results, route detail, saved routes, profile, login) and the map
└── data/                              data types, the ranking, the live and the mock repository
    └── rain/                          rain engine: Kakao client, KMA radar, scoring, covered walkways
app/src/main/assets/                   radar coordinate grid and covered walkways
tools/fetch_covered_paths.py           refreshes the covered walkways from OpenStreetMap
```

## Data sources and credits

- **Kakao**: place search and routes (Kakao REST API), and the map (Kakao Maps SDK for Android 2.15.2).
- **Korea Meteorological Administration (기상청)**: radar composites through KMA APIHub.
- **OpenStreetMap**: the covered walkways in `app/src/main/assets/covered_paths_osm.txt` are © OpenStreetMap contributors, available under the [Open Database License](https://www.openstreetmap.org/copyright).
- The rain engine started as a port of [froglike6/rainroute](https://github.com/froglike6/rainroute).

## Still to do

- Accounts, the rain setting and saved routes are kept in memory only, so they are lost when the app closes. Storing them in SQLite is still to come.
- Indoor shortcuts exist only in the mock data.
- The hand-made list of covered walkways is empty so far.
