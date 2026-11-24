# RainRoute

RainRoute is an Android app that finds public-transit and walking routes in Seoul and ranks them by how much rain you will walk in. The [Android project](android/) calls the [Spring Boot backend](backend/), which takes the routes from Kakao and estimates the rain on each one from Korea Meteorological Administration (KMA, 기상청) radar. Accounts and saved routes are kept on the phone.

It is a team project for the mobile app development course (모바일앱개발). The app works like the Naver Map phone app: the map fills the screen, the functions are buttons on top of it, and an account is optional. All text in the app is Korean.

## What it does

- **Route search**: "출발지" and "도착지" with place suggestions while typing, and a departure time up to six days ahead ("지금 출발" for now).
- **Results**: up to three transit routes and the walking route. Each shows the travel time, the minutes in the rain and how heavy it gets in KMA's words (e.g. "비 6분(약한 비)"), the fare and the transfers.
- **Ranking by rain**: routes are ordered by travel time plus a weight times the route's rain score. The weight comes from the "비를 얼마나 피하고 싶나요?" slider on the profile page, from "빠른 경로 우선" to "비 피하기 우선". Moving the slider re-sorts the routes already found.
- **Route detail**: the steps (walks shown as one step with the total distance), the rain on each step, and the route drawn on the map in colour by mode, with rainy walks in red.
- **Covered walkways**: walks underground (from Kakao) and along mapped arcades and building passages (from OpenStreetMap) count as dry.
- **Indoor shortcuts**: a route through a building is only offered when the building is open at that time (mock data only for now).
- **Account (optional)**: save, rename and delete routes, and keep the rain setting. Accounts are made with 회원가입 and stored on the phone (SQLite, salted password hashes). The demo account `demo` / `1234` exists only with the mock data.

[FEATURES.md](FEATURES.md) describes every function in detail.

## How the rain is estimated

The route server does this, and shares one radar download among all searches for 5 minutes:

1. It downloads the two latest KMA radar composites (500 m grid, 5 minutes apart) and estimates how the rain is moving between them.
2. It follows each route minute by minute and moves the observed rain forward to the time the traveller gets there. This works up to about two hours ahead.
3. Only time outdoors counts: walking and waiting at bus stops. Rides, stations, underground walks and covered walkways are dry.
4. Each outdoor minute adds the rain rate there, and heavy rain counts more than its share, so five minutes in a downpour weigh more than ten minutes of drizzle.

Missing radar data is never treated as dry. Such a route shows "비 정보 없음" and is listed after the others. The rain is an experimental estimate, not an official forecast.

## Getting started

You need:

- Android Studio recent enough for Android Gradle Plugin 9.4 (the Gradle 9.6 wrapper is included).
- A phone or emulator with Android 14 (API 34) or later on an **ARM** processor. The Kakao Maps SDK has no x86 libraries; the standard emulator images on Apple-silicon Macs are ARM.
- JDK 21 for the route server (for example `brew install openjdk@21`).
- Three API keys:

| Key | Where to get it | Used for | Goes to |
|---|---|---|---|
| `KAKAO_REST_API_KEY` | An app on [Kakao Developers](https://developers.kakao.com) | Place search, walking and transit routes | the route server |
| `KMA_API_KEY` | [KMA APIHub](https://apihub.kma.go.kr), with an approved application (활용신청) for the radar composite `nph-rdr_cmp1_api` | Radar | the route server |
| `KAKAO_NATIVE_APP_KEY` | The same Kakao app | The map | the app |

In the Kakao console, register the Android platform with the package name `com.example.rainroute` and the key hash of your signing key, and switch on the Kakao Map product.

**1. Start the route server** from the repository root.

```sh
cd backend
KAKAO_REST_API_KEY=... KMA_API_KEY=... ./gradlew bootRun   # listens on port 8082; GET /health answers when it is up
```

On Windows, set the same environment variables in PowerShell and run `.\gradlew.bat bootRun` from `backend/`. See the [backend guide](backend/README.md) for the radar cache and replay settings.

**2. Build the app** from a second terminal at the repository root, or open `android/` in Android Studio.

```sh
cd android
cp secrets.example.properties secrets.properties   # fill in KAKAO_NATIVE_APP_KEY, and RAINROUTE_BACKEND_URL if needed
./gradlew :app:installDebug                         # or Run 'app' in Android Studio
```

`RAINROUTE_BACKEND_URL` is the route server's address. A debug build uses `http://10.0.2.2:8082` when it is empty, which is the computer the emulator runs on. On a phone, use the computer's address on the same Wi-Fi (for example `http://192.168.0.12:8082`); debug builds allow plain HTTP, and Android 17 asks for the local-network permission (if it is refused, the app says why it cannot reach the server). A release build needs an HTTPS address. `secrets.properties` is git-ignored, and the settings can also be given as environment variables with the same names.

For a command-line build of the app on macOS, use Android Studio's JDK if the `java` on your PATH is old:

```sh
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
```

The Android tests use `FakeRainRouteRepository` for mock routes without a running server.

## Radar and replay

Tap **레이더** in the lower-right corner to see the latest Seoul-area KMA observation. The radar panel shows the observation time in Seoul time, the intensity legend and the source credit.

To enable **과거 관측 재생** in a debug build, run the route server with `RAINROUTE_RADAR_REPLAY_AT=2026-11-18T11:40` or another supported five-minute Seoul observation time. Selecting replay applies the recorded radar to subsequent route searches and labels the results with the original observation time. Select **현재 관측** to return to live weather. The app uses the route server's cache and credentials.

The route server can compare routes using the expected rain exposure across several radar motion scenarios. If it sends a calibrated `rain_probability`, the route card and detail show **비 맞을 확률 …% (RainRoute 추정)** for rain encountered outdoors during the trip. See the [backend guide](backend/README.md#경로-강수-추정-모델) for model settings and verification.

## Tests

```sh
cd android
./gradlew :app:testDebugUnitTest           # unit tests: the server's JSON, ranking, indoor shortcuts
./gradlew :app:connectedDebugAndroidTest   # device tests: the whole UI flow, the local database, the server client
```

The device tests use mock data and a small test server. Run the backend tests with `./gradlew test` from `backend/`. On Windows, use `.\gradlew.bat` for both projects.

## Project structure

```
android/app/src/main/java/com/example/rainroute/
├── RainRouteApplication.kt           the repository, kept for the whole app process
├── MainActivity.kt, RainRouteApp.kt   app state and navigation
├── ui/                                screens (search, results, route detail, saved routes, profile, login) and the map
└── data/                              data types, the ranking, the route server client, the local
                                       database (accounts, saved routes), the mock repository
android/app/src/debug/AndroidManifest.xml  local HTTP for debug builds
backend/src/main/                      route API, Kakao/KMA clients, rain scoring and data
backend/tools/                         covered-walkway data generator
```

## Data sources and credits

- **Kakao**: place search and routes (Kakao REST API, called by the route server), and the map (Kakao Maps SDK for Android 2.15.2).
- **Korea Meteorological Administration (기상청)**: radar composites through KMA APIHub. Since 18 September 2026 the 기상법 requires a source credit on every screen that shows KMA data or information made from it, so the app shows "비 정보: 기상청 레이더 자료를 재가공" under the rain numbers.
- **OpenStreetMap**: the covered walkways in the route server's `covered_paths_osm.txt` are © OpenStreetMap contributors, available under the [Open Database License](https://www.openstreetmap.org/copyright).
- The rain engine started as a port of [froglike6/rainroute](https://github.com/froglike6/rainroute).

## Still to do

- The login is not kept when the app closes (accounts and saved routes are); the user logs in again.
- Indoor shortcuts exist only in the mock data.
- The hand-made list of covered walkways is empty so far.
