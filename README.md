# RainRoute

**Install the app:** download `RainRoute-debug.apk` from the newest build in [Releases](https://github.com/Lightmag3/RainRoute/releases) and install it on a phone with Android 14 (API 34) or later. The app gets its routes and rain estimates from the team's demo route server (`https://rainroute.hynx.dev`), so route search works only while that server is running.

RainRoute is an Android app that finds public-transit and walking routes in Seoul and ranks them by how much rain you will walk in. The [Android project](android/) calls the [Spring Boot backend](backend/), which takes the routes from Kakao and estimates the rain on each one from Korea Meteorological Administration (KMA, 기상청) radar. Accounts and saved routes are kept on the phone.

It is a team project for the mobile app development course (모바일앱개발). The Android interface requests English map labels and displays Kakao station names using [Seoul Metro’s station-by-line directory](https://data.seoul.go.kr/dataList/OA-15442/S/1/datasetView.do), e.g. **Heukseok Station (Line 9)**. Other Korean place names and suggestion addresses are shown in English only: common words are translated (센터 → Center, 대학교 → University), well-known universities use their own English names, and the rest follows the Revised Romanization of Korean (e.g. **Jamsil Metropolitan Transfer Center**, **Seoul Dongjak-gu Heukseok-ro 84**). This works offline and does not change the name or coordinates used for routing. Provider instructions outside the recognized place names can still be in Korean.

![RainRoute on a Pixel emulator: plan, enter stops, compare routes and start one, read an itinerary, follow a trip in progress, view the map, reopen saved trips and set preferences](docs/screenshots/english-walkthrough.png)

The **Navy Umbrella** walkthrough shows a Seoul Station → Gangnam trip on a Pixel emulator, using the app’s sample data (`FakeRainRouteRepository`) rather than a live search. The radar reading in the map header appears only with the route server. Without a Kakao key the map is a labelled schematic drawn from route geometry; a key registered for the app’s package enables street maps.

## What it does

- **Plan**: start on the map with **Find a route**, try an editable Seoul Station → Gangnam example, or return to your last search. Pick the origin and destination in order, swap them for the return trip, and choose **Leave at** or **Arrive by**. **Find routes** stays within reach while typing.
- **Compare**: route sheets highlight the first option and show how the others differ in minutes of travel and rain. Recognized transit services are named (for example **Line 4 → Line 2**). **Rain priority** reorders the current results; **Departure times** compares timing options. If route rain is unknown, the app does not infer a dry trip from the area radar.
- **Use the itinerary**: **Start trip** and **Save route** are always visible below the steps. **View map** reveals more of the map; the compact trip summary takes you back. An active trip survives tab changes and browsing another route. **Plan** returns to it for **Recheck rain** or **End trip**.
- **Saved**: guests who log in to save a route go directly to naming it. Open an itinerary from the library, or use its menu to rename it, configure commute alerts, or delete it with confirmation.
- **Covered walkways**: walks underground (from Kakao) and along mapped arcades and building passages (from OpenStreetMap) count as dry.
- **Indoor shortcuts**: a route through a building is only offered when the building is open at that time (mock data only for now).
- **Account (optional)**: sign up to save, rename and delete routes, and keep the rain setting. Accounts are stored on the phone (SQLite, salted password hashes). The demo account `demo` / `1234` exists only with the mock data.

[FEATURES.md](FEATURES.md) describes every function in detail.

## How the rain is estimated

The route server does this, and shares one radar download among all searches for 5 minutes:

1. It downloads the two latest KMA radar composites (500 m grid, 5 minutes apart) and estimates how the rain is moving between them.
2. It follows each route minute by minute and moves the observed rain forward to the time the traveller gets there. This works up to about two hours ahead.
3. Only time outdoors counts: walking and waiting at bus stops. Rides, stations, underground walks and covered walkways are dry.
4. Each outdoor minute adds the rain rate there, and heavy rain counts more than its share, so five minutes in a downpour weigh more than ten minutes of drizzle.

Missing radar data is never treated as dry. A route with `rain_minutes: null` shows **강수 정보 없음** (no precipitation information) and is listed after ranked routes. Zero means the estimated time in rain is zero. The estimate is not an official forecast.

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

To try the same UI beside an existing install on an emulator, run `./gradlew :app:installPreview` in `android/`, then open **RainRoute Preview**. Its package (`com.example.rainroute.preview`) and accounts are separate. It uses the configured backend (by default `http://10.0.2.2:8082`), not fabricated weather. Without a `RAINROUTE_PREVIEW_MAP_KEY` registered for that package, it shows a labelled schematic with the returned route geometry. Preview instrumentation tests can be built with `-Prainroute.testBuildType=preview :app:assemblePreviewAndroidTest`.

### Build an APK in GitHub Actions

Open **Actions → Build Android APK → Run workflow** to build a debug APK. Android changes also trigger the workflow on pushes to `main` and on pull requests targeting `main`.

Each successful `main` build publishes `RainRoute-debug.apk` as a numbered prerelease in [GitHub Releases](https://github.com/Lightmag3/RainRoute/releases). Pull request builds make the APK available in the run's **RainRoute-debug** artifact.

To connect a `main` build to the demo server and Kakao Maps, set the repository variable `RAINROUTE_BACKEND_URL` and the Actions secrets `RAINROUTE_API_KEY` and `KAKAO_NATIVE_APP_KEY`. For a consistent debug signature across builds, set `RAINROUTE_DEBUG_KEYSTORE_BASE64` to the Base64-encoded standard Android debug keystore and register its key hash for `com.example.rainroute` in Kakao Developers. Builds without that secret use the runner's generated debug signature.

## Radar and replay

Tap **KMA radar** beside the RainRoute badge on the map. The slider requests `GET /api/mad/radar?lead_minutes=N` in five-minute steps from 0 to 120. The frame displays the server’s `valid_at` in Seoul time, not the timestamp of the original observation.

To enable **Replay observation** in a debug build, run the route server with `RAINROUTE_RADAR_REPLAY_AT=2026-11-18T11:40` or another supported five-minute Seoul observation time. Selecting replay applies the recorded radar to subsequent route searches and labels the results with the original observation time. Select **Live radar** to return to live weather. The app uses the route server's cache and credentials.

If the server sends a calibrated `rain_probability`, the route card and detail show the **chance of rain exposure (RainRoute estimate)** for time outdoors. See the [backend guide](backend/README.md#경로-강수-추정-모델) for model settings and verification.

## Departure planning and commute rain

- **Arrive by** sends `arrive_by` to `POST /api/mad/timing`, with no fixed departure. Results use the server’s deadline-matching routes. **Compare departure times** shows the planned route and the alternatives the server actually offers, with bars for estimated minutes in rain (not probabilities). An arrival search reuses its timing response while the rain preference matches. Selecting an option opens its returned itinerary without another route lookup.
- The route detail graph plots `rain_timeline` samples in elapsed minutes and mm/h.
- **Start trip** in route detail follows the trip with the phone’s position when location is allowed (GPS fixes matched to the route line), and with the plan’s clock when it is not or when there is no fix. The trip keeps running with the screen off and warns by notification about three minutes before a step in the rain. **Recheck rain** sends the same segments and how far along the traveller is to `POST /api/mad/exposure` for the remaining trip; this also happens by itself every five minutes.
- **Show rain on the map** in the radar picture draws the radar’s rain areas over the map with a time slider and play. Touching the rain graph of a route marks that minute on the route and moves the rain on the map to it. This needs the `bounds` of `GET /api/mad/radar`.
- **Saved → route menu → Commute alerts & widget** selects one route and a weekday departure time in Seoul. Add **RainRoute · Commute rain** from Android’s widget picker. It refreshes for the next departure and can be tapped to refresh manually. Optional notifications request a fresh `/exposure` estimate about 20 minutes before departure; Android background scheduling and network availability affect delivery. Removing the commute, deleting its saved route, or logging out clears the widget data and reminders.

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

## Development

RainRoute was developed from 2026-11-18 to 2026-12-14. The commit history here is the team's working history, with internal team notes, IDE settings and a PDF copy of the app guide removed, and personal and machine-local e-mail addresses in the commit records replaced with GitHub no-reply addresses; pull request numbers in commit messages refer to that working repository.

AI coding tools were used during development: Claude Code (Anthropic) and GitHub Copilot. Commits made with these tools are recorded under the team member who used them; the tools' own author names, co-author lines and session links were taken out of the commit records.

## Data sources and credits

- **Kakao**: place search and routes (Kakao REST API, called by the route server), and the map (Kakao Maps SDK for Android 2.15.2).
- **Korea Meteorological Administration (기상청)**: radar composites through KMA APIHub. Since 18 September 2026 the 기상법 requires a source credit on every screen that shows KMA data or information made from it, so the app shows "Rain data: KMA radar rainfall (HSR), processed by RainRoute" under the rain numbers (the same wording the server sends).
- **OpenStreetMap**: the covered walkways in the route server's `covered_paths_osm.txt` are © OpenStreetMap contributors, available under the [Open Database License](https://www.openstreetmap.org/copyright).
- The rain engine started as a port of [froglike6/rainroute](https://github.com/froglike6/rainroute).

## Still to do

- A trip under way is not kept if the app is force-stopped.
- Indoor shortcuts exist only in the mock data.
- The hand-made list of covered walkways is empty so far.
