# RainRoute: app functions

RainRoute is a route planner for Seoul that ranks public-transit and walking routes by how much rain the traveller will walk in. It looks and works like the Naver Map phone app: the map fills the screen, the functions are buttons on top of it, and an account is optional.

The routes and the rain come from the [Spring Boot backend](backend/), which asks Kakao for the routes and estimates the rain from KMA radar. Accounts, the rain setting and saved routes are kept on the phone.

The interface is in English, with bundled DM Sans and a navy palette in light and dark mode. Picked places have display-only English labels in search, results, directions and saved trips. Editing a picked name restores the source spelling; free-text searches and user-named saved routes are not translated.

## Screens and navigation

| Part | What it does |
|---|---|
| Start screen | Opening the app shows the RainRoute icon on the app's background (light or dark). It pops in, then the app opens from it in a widening circle, in about a second and a half. It plays once per launch, not when the phone is turned or the theme changes. |
| Map | The planning sheets leave a map viewport above them. In map view, drag or pinch the live map, or use zoom and recenter controls. The map stays flat and north-up. |
| Navigation | **Plan**, **Saved** and **Profile** are labeled bottom tabs. The map landing page offers a new trip, an editable example or the last search, and a line with what the radar currently shows. The radar chip in the map header opens area conditions, distinct from a route’s rain estimate; its dot pulses while the reading is a current observation, and the reading is fetched again every five minutes. |
| Rain on the map | **Show rain on the map** in the radar picture lays the same rain over the map as areas (light, moderate, heavy, no data), starting at the moment the picture’s slider is on. In map view a time bar says which moment is shown and has a slider through the two hours of forecast, **Play**, and a close button; with a sheet open, the radar chip says the moment instead. The areas are the outlines of the radar’s 500 m cells, placed with the corners the route server sends (`bounds`); a server that does not send them cannot offer the layer. |
| Map and sheets | Plan, Compare and Itinerary use bottom sheets with a three-part progress track and a **View map** action. Swiping the sheet’s heading down (or tapping its handle) folds it to the map; swiping the handle up or tapping it opens it again. A compact summary reopens the current form, results or itinerary. Saved trips and account settings have their own pages. |
| Buttons | One main action per screen is filled navy with an icon (Find routes, Start trip, Recheck rain, Open itinerary); the action beside it is outlined (Save route, End trip); small actions inside a heading are tinted (View map, Swap stops). A button that records something done (**Route saved**) is tinted, not greyed out. |
| Motion | Changing stage slides the new content in from the side it lies on; reordered routes move to their new places. While routes load, outlines of the cards stand in for them. Decoration that moves by itself (rain over the map, the sweep and route pulse on the schematic, pulsing dots) stops when the system’s animations are off. |
| Back button | Goes back one step inside the panel. With the panel folded on a route, Back first brings the route details back. With nothing open, Back leaves the app. |
| Rotation and settings | Turning the phone, switching dark mode, or changing the font size, bold text, display size or language keeps everything as it was (search, results, login, saved routes). |

## Route search

- **From and To.** Pick a matching place to keep its coordinates, or type a name to look up when searching. Swap stops moves both names and their coordinates together.
- **Trip time.** The compact time row defaults to Leave now. Change opens a Leave at / Arrive by editor: choose a day, tap the clock to enter a time, or use five-minute adjustments. Times are in Seoul time and can be set up to six days ahead. Apply commits the change; Cancel leaves the trip untouched.
- **Find routes** works without an account.

## Results

- Up to three public-transit routes and the walking route from Kakao, through the route server.
- **Ranked by rain**: the compact Rain priority control offers the same five choices as Profile. The featured route is marked “Recommended” when rain could be estimated. Alternatives compare travel minutes and known wet minutes against that route; missing rain data is never counted as zero.
- **Source credit** appears below the results, itinerary and saved routes.
- Cards show duration, exposure, fare when known, transfers, shortcut hours and a journey bar proportional to step durations. Rainy steps are striped. The meter fills one umbrella per two wet minutes (rounded up), plus one for moderate rain or two for heavy rain, capped at five. Dry trips show five outlines; unknown rain is explicitly labelled and has no meter.
- When no route could be ranked by rain, the results explain that they are sorted by duration, mark the first as “Fastest” rather than “Recommended”, and show the provider’s reason when available.
- Routes through a building that is closed or has unknown opening hours are left out (see Indoor shortcuts).
- Tapping a route opens it and draws it on the map. The featured route also has **Start trip**, which opens it with the trip already under way; it is offered only for a search that leaves now, while no other trip is in progress.
- The refresh control beside the filters searches again. After five minutes a leave-now answer says how old it is and the control is highlighted.
- Cards include estimated arrival and show the date for an overnight trip. Returning from a route keeps the results list position; a new search or changed ranking starts at the top.
- An arrival deadline filters trips starting now and departures the server recommends within the next 30 minutes; it is not a timetable lookup for the last train of the day. Compare departure times shows the returned options against the baseline on the same wet-minutes scale when those values differ. Missing estimates have no bar. Choosing a departure uses the supplied route without asking Kakao for it again.

## Route detail

- A pinned itinerary header shows the destination, duration, times, fare and transfers. Below it are the journey bar, rain advice and actual steps. Supported Kakao ride descriptions list the service and station pair instead of repeating generic “Subway” labels.
- **On the map**, the selected route is fitted to the visible area (on a trip under way, the camera follows the traveller instead; see Start trip). Each subway line has its colour from the Seoul subway map (Line 2 green, Line 4 sky blue, …; sand for a line the app does not know), bus green, walking grey, indoor paths pale blue and rainy stretches navy. A green dot marks the start and a red dot the destination. Decorative rain follows the system animation setting. If live tiles are unavailable, a labelled illustration shows the route geometry when available; tap its label for diagnostics.
- The steps are a rail in each step’s colour: solid for a ride, dotted for walking and waiting, dashed in the rain. **Map key** lists only the kinds of step this route has.
- **Save route** and **Start trip** stay in the itinerary footer. Signing in to save opens the naming dialog for the original trip. After a successful save, the button reads **Route saved**. While traveling, the footer offers **End trip** and **Recheck rain**; leaving and returning to Plan retains the active trip.
- **Start trip** asks for the phone’s location and for notifications (both optional). With precise location the trip is followed by GPS: the status card says **Live position**, how long is left and the arrival time; the journey bar, the step marked **Now**, the folded trip summary and a dot on the map (with the route behind it faded) show where the traveller is. On the Kakao map the camera follows that dot, a few streets around it; dragging or pinching the map stops following so the traveller can look around, the zoom buttons set how close it follows, and the centre button (**Follow my position**) starts following again. Without a position (refused, only approximate, indoors, underground) the trip keeps to the plan from the last known place, says **By the clock** and why, and offers **Allow location**. Once the plan’s time is up the card says so and **End trip** becomes the main action.
- How positions are matched to the route (`RouteMatcher`): a fix is put on the nearest point of the route ahead of the last one, so progress never runs backwards on noise; fixes worse than 50 m are ignored; a planned wait holds the traveller at the stop; leaving the route takes three fixes in a row more than 90 m away, and one fix back on it ends that. **Off the route**, the card offers **Find a route from here**, which ends the trip and searches from the current position. Arriving (a fix within 40 m of the end) ends the trip and says so.
- A trip under way keeps going with the screen off (a foreground service with a notification: arrival time, current step, progress, **End trip**). Every five minutes it asks the server for the rain on the steps still ahead, and about three minutes before a step in the rain it sends a notification such as “In 3 min: Walk 6 min · light rain”, once per step. The trip is kept for the app process, so it is still there after Android has rebuilt the screen; it is not kept if the app is force-stopped.
- The rainfall graph shows the server’s timeline when available, with its peak marked. Touching or dragging across it picks a minute: that place is marked on the route on the map, and the rain on the map (when shown) moves to the forecast for that moment. While the rain plays, the mark runs along the route with it. Start trip and Recheck rain reassess the remaining steps against live radar from where the traveller is, including for a saved route; while a trip is under way this is also repeated every five minutes.
- Debug builds have **Demo: walk this trip at 12× speed** on the status card: a stand-in traveller keeps to the plan, for showing travel mode without making the trip.

## Saved routes

- Needs an account. A guest who taps **Saved** is taken to the login page and then to the library.
- Each card shows its journey bar and **Open itinerary**. Its menu offers Rename, commute settings and Delete. Deletion requires confirming the named trip; canceling leaves it intact. New saves show their date; older saves without a recorded date leave it blank.
- Set a saved route as the weekday commute for the home-screen widget and optional pre-departure notifications. Both request exposure for the selected departure in Seoul time.

## Profile page

A separate page with a Back button, account status, a five-stop slider and an explanation of the radar estimate.

- **Account**: Log in or Sign up on the same screen. Accounts are optional and stored only on the phone (SQLite; salted password hashes). Whoever is logged in stays logged in when the app is closed and opened again, until they log out. The demo account `demo` / `1234` exists only with mock data.
- **How much do you want to avoid rain?** Drag or tap from Lowest through Highest, with Medium as the default. TalkBack reads the selected word. The gesture exclusion is limited to the slider.
- How the slider is used: routes are ranked by travel time in minutes + weight × rain score. The weights from left to right are 0.2, 0.5, 1.5, 4 and 10, so each stop to the right counts the rain about 2.5–3 times as much. 조금, 보통 and 많이 keep the weights of the old three choices; the two ends are new. Routes whose rain is unknown come after the others, quickest first. The weights and the ordering are in one place (`RainAvoidance` and `rankRoutes` in `data/Models.kt`), used by the mock search and by the list on the screen. The route server ranks with the same weights and rule (`MadModels.kt` in the server repo).
- A guest's choice lasts while the app is open; a new account starts with the guest's choice; logging in brings back the account's own choice.

## How the rain is estimated

The route server does all of this; the app shows the result.

- Two radar composites from the Korea Meteorological Administration (KMA APIHub, `nph-rdr_cmp1_api`, 500 m grid, 5 minutes apart). The motion of the rain is estimated from the two, and the rain is moved forward along that motion.
- Each route is followed minute by minute. Only time spent outdoors counts: walking and waiting at a bus stop. Buses, subways, walks inside stations and covered walks count as dry.
- **The amount of rain counts, not only the time in it.** Each outdoor minute adds the rain rate (mm/h) met there, and heavy rain counts more than proportionally (R × (1 + R/10)), so 5 minutes in a downpour weigh more than 10 minutes of drizzle. The ranking uses this score together with the travel time and the profile setting. The estimate also counts as less certain further ahead. The radar reaches about two hours ahead; later trips are sorted by time only, with a note.
- **Minutes in rain** count any rain expected within about 250 m of the route. Peak intensity is shown as drizzle (below 0.1 mm/h), light (below 3), moderate (below 15), heavy (below 30), or very heavy rain.
- Missing radar data is never treated as dry: `rain_minutes: null` shows “강수 정보 없음”.
- **Cells removed by KMA's quality control** are marked −20100 in the composite (a code missing from KMA's format sheet, which lists −20000, −25000 and −30000). They are scattered single cells, a different few percent in every frame (about 4% of the cells around Seoul on 2026-11-18), and when they counted as unknown, most routes in rainy weather had no rain estimate. Such a cell now takes the average of the known cells around it; with none known around it, it stays unknown.
- This is an experimental estimate, not an official forecast. The app no longer shows the score or a sentence saying so.
- **KMA must be credited.** The server sends processing attribution as `rain_source`; the app displays it alongside the route information. If KMA estimates arrive without a source, the app supplies its KMA processing credit (`RADAR_CREDIT` in `data/RainRouteJson.kt`).

## Covered walkways

The radar cannot see roofs, so covered parts of a walk are marked on the route itself and the rain there is not counted.

- **Underground**: Kakao says when a walk goes underground ("지하보도 이용"). Those steps are covered. A street often runs right above an underground passage or mall, so underground walkways are never matched by position.
- **OpenStreetMap**: covered walkways (`covered=yes/arcade/colonnade`), passages through buildings (`tunnel=building_passage`) and corridors in the Seoul radar area. The backend reads [covered_paths_osm.txt](backend/src/main/resources/covered_paths_osm.txt), generated by [fetch_covered_paths.py](backend/tools/fetch_covered_paths.py).
- **Upper floors are left out**: a walkway whose name puts it on the 2nd floor or higher ("평화시장 2층 3층 연결 통로", "4층 통로", "3F") is not used, because a walk on the street below would look covered. OpenStreetMap's `layer` tag is not a floor number, so the name is checked as well. The generator leaves them out, and the backend drops them from the OpenStreetMap file when it loads it.
- **Hand-made list**: [covered_paths_manual.txt](backend/src/main/resources/covered_paths_manual.txt) holds checked covered paths missing from OpenStreetMap.
- **Matching**: a walk counts as covered only where it runs along a covered walkway (within 6 m and in the same direction, for at least 20 m). Crossing an arcade, crossing a road between two covered stretches, or walking past a building does not count. Building outlines are not used, so routes do not look drier than they are.
- **Checked on real data** (2026-11-17): on 9 ordinary Kakao walks in central Seoul nothing was marked; on walks Kakao planned along the longest mapped covered walkways, every walk that followed one was marked (e.g. 피마길, 석촌호수로12길), with the road crossings in between left open.
- The route detail credits “Covered paths: Kakao, © OpenStreetMap contributors”.

## Indoor shortcuts

- A route step can be an indoor shortcut through a building, with the building's opening hours.
- Such a route is only offered when the building is known to be open at the departure time and still open when the traveller has walked through it. Closed or unknown opening hours: the route is left out of the results.
- The step shows “Covered · Open until HH:mm” (or “Open 24 hours”).
- **For now only the mock data has shortcuts**: “Building shortcut” (open 07:00–23:00) and “Shopping arcade shortcut” (unknown hours, so it is not offered).

## Data sources and keys

| Source | Used for | Where the key goes |
|---|---|---|
| Kakao REST API | Place search and suggestions, walking and transit routes | Route server: environment variable `KAKAO_REST_API_KEY` |
| [Seoul Metro / Seoul Open Data Plaza, OA-15442](https://data.seoul.go.kr/dataList/OA-15442/S/1/datasetView.do) | Official station spellings. The offline `seoul-stations.tsv` snapshot (2026-11-25) contains Korean name, line and English name from the public station-by-line sheet. Unlisted names use the app's own `Romanizer` (translated common endings, known university names, Revised Romanization), not a guessed English brand name. | none |
| Kakao Maps SDK (Android, v2.15.2) | The map | App: `KAKAO_NATIVE_APP_KEY` in `secrets.properties` |
| KMA APIHub | Radar composites | Route server: environment variable `KMA_API_KEY` |
| OpenStreetMap (Overpass API) | Covered walkways, downloaded ahead of time | none |

The app's `secrets.properties` (not in version control; copy `secrets.example.properties`) holds `KAKAO_NATIVE_APP_KEY` and `RAINROUTE_BACKEND_URL`, the route server's address. A debug build uses `http://10.0.2.2:8082` when it is empty, which is the computer the emulator runs on; a phone needs the computer's address on the same Wi-Fi, and a release build needs HTTPS. The Kakao REST and KMA keys are no longer built into the app. In the Kakao developer console the Android platform must be registered with the package name `com.example.rainroute` and the key hash of the signing key, and the Kakao Map product must be switched on. The KMA key needs an approved application (활용신청) for the radar API.

## Still mock or limited

- A trip under way is kept in memory: it survives the screen being rebuilt and the app being in the background, not the app being force-stopped.
- Rain on the map, the traveller’s dot and the picked minute are drawn on the Kakao map with its shape, label and route-line layers. That code has only been compiled, not run: the preview build used for checking has no Kakao key, so it was checked on the schematic map.
- The app needs the route server running. If it is unreachable, the error asks the user to check its address and availability.
- Indoor shortcuts exist only in the mock data.
- The hand-made covered-walkway list is empty.
- The Kakao map needs an ARM phone or ARM emulator (the SDK has no x86 libraries).

## Code map

| File | What is in it |
|---|---|
| `RainRouteApplication.kt`, `MainActivity.kt` | The repository, kept for the whole app process; the one Activity |
| `RainRouteApp.kt` | Navigation, search and account state; ties the trip under way, the rain layer and the picked minute to the screens |
| `travel/RouteMatcher.kt` | The route as a line with the plan’s times (`RouteLine`), and following a traveller along it from position fixes (`RouteMatcher`) |
| `travel/TravelMode.kt`, `travel/DeviceTravel.kt` | What the screens ask of a trip under way; the one that uses the phone’s position; when to warn about rain (`dueRainAlerts`) |
| `travel/TripSession.kt`, `travel/TripService.kt`, `travel/TripNotifications.kt` | The trip kept for the app process (matching, rechecks, alerts), the foreground service that listens for positions, and the notifications |
| `data/rain/RainAreas.kt` | Radar cells to outlines of rain on the ground (marching squares, simplified, with holes) |
| `ui/RainLayer.kt` | Loading and playing the rain pictures for the map, and the time bar |
| `ui/TripShell.kt` | Labeled navigation, map header, landing page, sheet headers and map summaries |
| `ui/SearchScreen.kt` | Search form, place suggestions, departure time steppers |
| `ui/ResultsScreen.kt`, `ui/RouteDetailScreen.kt`, `ui/SavedRoutesScreen.kt` | Results, route detail, saved routes |
| `ui/ProfileScreen.kt`, `ui/LoginScreen.kt` | Profile page and login page |
| `ui/Common.kt` | Shared labels, colours and time formats |
| `ui/map/RouteMap.kt` | The Kakao map and drawing the chosen route |
| `data/Models.kt`, `data/RainRouteRepository.kt` | Data types, the order of the routes (`rankRoutes`), and what the screens ask of the backend |
| `data/BackendRainRouteRepository.kt` | Search and place suggestions through the route server; accounts and saved routes through the local store |
| `data/LocalRainRouteStore.kt` | Accounts (salted PBKDF2 hashes), who is logged in, the rain setting and saved routes in SQLite |
| `data/RainRouteJson.kt` | The route server's JSON and the stored routes; the KMA credit text |
| `data/FakeRainRouteRepository.kt` | Mock data, accounts and saved routes, for the UI tests and for trying the app without the server |
| `data/IndoorShortcuts.kt` | The opening-hours rule for indoor shortcuts |
| `data/rain/Geo.kt` | A position, the error the screens show, and the line helpers of the mock data |
| `backend/` | The rain engine, Kakao and KMA clients, covered walkways, `tools/fetch_covered_paths.py` |

## Tests

- Unit tests (`./gradlew :app:testDebugUnitTest` in `android/`) cover the route JSON, opening hours and ranking, following a route from noisy and missing position fixes, when a rain warning is due, the outlines of rain areas, and which forecast picture goes with a minute of a trip. Run the radar and cache tests with `./gradlew test` in `backend/`.
- UI tests (`app/src/androidTest`, run on a device or emulator): the whole flow with mock data and no map key, covering search, suggestions, time picker, results, route detail, folding the panel, login, saved routes, profile, the rain slider (dragged and set the way TalkBack does, and how it re-sorts the routes already found), covered steps and indoor shortcuts, and the source credit. `SettingsChangeTest` checks that dark mode, font size and the other usual setting changes do not restart the screen. `TravelFlowTest` checks a trip followed by position, off the route, arriving and outliving its screen, the minute picked on the rain graph, and the restored login. `RadarControlTest` also checks the rain layer and its time bar. `LocalRainRouteStoreTest` checks accounts, password hashes, the kept login, upgrading an older database and saved routes, and `BackendRainRouteRepositoryTest` checks the requests and the handling of answers and errors against a small test server.
