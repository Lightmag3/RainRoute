# RainRoute: app functions

RainRoute is a route planner for Seoul that ranks public-transit and walking routes by how much rain the traveller will walk in. It looks and works like the Naver Map phone app: the map fills the screen, the functions are buttons on top of it, and an account is optional.

The routes and the rain come from the RainRoute route server ([kyjae/rainroute-backend](https://github.com/kyjae/rainroute-backend), Spring Boot), which asks Kakao for the routes and estimates the rain from KMA radar. Accounts, the rain setting and saved routes are kept on the phone.

All text in the app is Korean. Names in quotes below are the labels the user sees.

## Screens and navigation

| Part | What it does |
|---|---|
| Map | The Kakao map fills the screen and is always there. Drag, pinch and double-tap to move and zoom; "+"/"−" buttons in the bottom right. The map stays flat and north-up (tilt and rotation are off). |
| Top buttons | "길찾기" (route search), ★ (saved routes) and the profile button. After logging in, the profile button shows the first letter of the user name. |
| Panel | 길찾기 and ★ open a panel under the top buttons. The ⌃ handle at its bottom folds it away so only the map shows; tapping the top button again brings it back where it was left. |
| Back button | Goes back one step inside the panel. With the panel folded on a route, Back first brings the route details back. With nothing open, Back leaves the app. |
| Rotation and settings | Turning the phone, switching dark mode, or changing the font size, bold text, display size or language keeps everything as it was (search, results, login, saved routes). |

## Route search (길찾기)

- **"출발지" and "도착지".** While the user types, matching places are listed under the field (Kakao's place search, through the route server). Tapping one fills the field in and keeps its exact position, so the route starts from that place. Typed text that was not picked is looked up when searching.
- **Departure time.** A line shows the chosen time, e.g. "오늘 오후 03:22 출발", above a row of steppers: day ("오늘", "내일", "모레", then the date), hour and minute (in 5-minute steps), each with ‹ › arrows. Up to 6 days ahead; times in the past cannot be chosen. "지금 출발" goes back to leaving now. A chosen time that has passed by the time of the search counts as now.
- **"경로 찾기"** searches. Search works without an account.

## Results

- Up to three public-transit routes and the walking route from Kakao, through the route server.
- **Ranked by rain**: each route gets a rain exposure score, and the ranking weighs travel time against rain according to the slider on the profile page (아주 조금 … 아주 많이). The first route is marked "추천 경로" when rain could be estimated. Moving the slider re-sorts the routes already on the screen; no new search is needed.
- **Source credit**: under the list, "비 정보: 기상청 레이더 자료를 재가공" (with the mock data: "비 정보: 예시 데이터"). The same line is under the steps of a route and under the saved routes.
- Each route shows a summary: travel time, minutes in the rain with how heavy it gets at worst ("비 7분(약한 비)", or "비 정보 없음"), fare (left out when free or unknown) and transfers ("환승 1회" / "환승 없음"). Long times read "1시간 53분".
- When no route could be ranked by rain, the reason is shown above the list (for example the radar is unavailable, or the departure is more than about two hours ahead).
- Routes through a building that is closed or has unknown opening hours are left out (see Indoor shortcuts).
- Tapping a route opens it and draws it on the map.

## Route detail

- Only "뒤로" at the top, without a route name such as "버스 → 버스" (the steps say which buses and trains it takes). Then the summary line and a colour legend. When the rain could not be estimated, a short note says why.
- **Steps**: waits, bus and subway rides with their lines and stops, and walks. Walking is not listed turn by turn: neighbouring walking steps are one step with the total time and distance, e.g. "도보 · 4분 / 200m 걷기". A single step inside a station keeps Kakao's wording ("흑석역 3번 출구까지 역사 내 이동").
- Each step shows how long and how heavy the rain will be, e.g. "비 맞는 시간: 4분 · 약한 비 (최대 1.6mm/h)".
- **Covered steps** (see Covered walkways) show "지붕 있음 · 비 안 맞는 시간 N분", and the top of the screen shows the total ("지붕 있는 길 N분 …"). An indoor shortcut shows "지붕 있음 · HH:mm까지 열림" instead.
- **On the map** the chosen route is drawn under the panel and fitted to the part of the map that can be seen, each part in its own colour: subway blue, bus green, walking grey, indoor and covered light grey, rainy walking red. A green dot marks the start, a red dot the destination.
- **Saving**: logged-in users can name and save the route ("경로 저장"). Guests see "로그인하고 이 경로 저장", which goes to the login page and comes back to the same route.

## Saved routes (★)

- Needs an account. A guest who taps ★ is taken to the login page and then to the saved routes.
- List of saved routes with "열기" (open on the map), "이름 변경" (rename) and "삭제" (delete).

## Profile page

A separate full page (not a panel), with "뒤로" to return to the map.

- **Account**: "로그인", "회원가입" (sign up), "로그아웃". An account is optional; it is only needed to save routes and to keep the setting below. The login page is also a full page. Accounts are made with 회원가입 and kept on the phone (SQLite; passwords only as salted hashes). The demo account `demo` / `1234` exists only with the mock data.
- **"비를 얼마나 피하고 싶나요?"**: a slider with five stops, "빠른 경로 우선" at the left end and "비 피하기 우선" at the right. The stops are 아주 조금, 조금, 보통 (the default), 많이 and 아주 많이. The chosen word is shown next to the question, with a sentence under the slider saying what it does (e.g. "조금 돌아가더라도 비를 덜 맞는 경로를 추천합니다."). Drag the thumb or tap a stop. TalkBack reads the word, not a number. With gesture navigation, a swipe on the slider moves the thumb even at the screen edge (where it would otherwise be Android's Back gesture); Back still works from the edge everywhere else on the page.
- How the slider is used: routes are ranked by travel time in minutes + weight × rain score. The weights from left to right are 0.2, 0.5, 1.5, 4 and 10, so each stop to the right counts the rain about 2.5–3 times as much. 조금, 보통 and 많이 keep the weights of the old three choices; the two ends are new. Routes whose rain is unknown come after the others, quickest first. The weights and the ordering are in one place (`RainAvoidance` and `rankRoutes` in `data/Models.kt`), used by the mock search and by the list on the screen. The route server ranks with the same weights and rule (`MadModels.kt` in the server repo).
- A guest's choice lasts while the app is open; a new account starts with the guest's choice; logging in brings back the account's own choice.

## How the rain is estimated

The route server does all of this; the app shows the result.

- Two radar composites from the Korea Meteorological Administration (KMA APIHub, `nph-rdr_cmp1_api`, 500 m grid, 5 minutes apart). The motion of the rain is estimated from the two, and the rain is moved forward along that motion.
- Each route is followed minute by minute. Only time spent outdoors counts: walking and waiting at a bus stop. Buses, subways, walks inside stations and covered walks count as dry.
- **The amount of rain counts, not only the time in it.** Each outdoor minute adds the rain rate (mm/h) met there, and heavy rain counts more than proportionally (R × (1 + R/10)), so 5 minutes in a downpour weigh more than 10 minutes of drizzle. The ranking uses this score together with the travel time and the profile setting. The estimate also counts as less certain further ahead. The radar reaches about two hours ahead; later trips are sorted by time only, with a note.
- **"비 N분"** counts the minutes in which any rain is expected within about 250 m of the route, light or heavy. How heavy is shown next to it in the words the Korea Meteorological Administration uses for rain per hour: 빗방울 (below 0.1 mm), 약한 비 (up to 3 mm; KMA's own 약한 비 starts at 1 mm), 보통 비 (3–15 mm), 강한 비 (15–30 mm), 매우 강한 비 (30 mm and more).
- Missing radar data is never treated as dry: such a route is shown as "비 정보 없음".
- **Cells removed by KMA's quality control** are marked −20100 in the composite (a code missing from KMA's format sheet, which lists −20000, −25000 and −30000). They are scattered single cells, a different few percent in every frame (about 4% of the cells around Seoul on 2026-11-18), and when they counted as unknown, most routes in rainy weather had no rain estimate. Such a cell now takes the average of the known cells around it; with none known around it, it stays unknown.
- This is an experimental estimate, not an official forecast. The app no longer shows the score or a sentence saying so.
- **KMA must be credited.** Since the 기상법 amendment in force from 2026-09-18, data from KMA, and information made from it, must carry a source credit on the screen that shows it (fine up to 500,000 won), and processed data must say so. Hence the one line "비 정보: 기상청 레이더 자료를 재가공" wherever rain numbers are shown. The server sends it with each route as `rain_source` (`RADAR_CREDIT` in its `MadRouteMapper.kt`), and the app keeps it as `Route.rainSource`. If a server sends rain numbers without a source, the app shows the same text (`RADAR_CREDIT` in `data/RainRouteJson.kt`).

## Covered walkways

The radar cannot see roofs, so covered parts of a walk are marked on the route itself and the rain there is not counted.

- **Underground**: Kakao says when a walk goes underground ("지하보도 이용"). Those steps are covered. A street often runs right above an underground passage or mall, so underground walkways are never matched by position.
- **OpenStreetMap**: street-level covered walkways (`covered=yes/arcade/colonnade`), passages through buildings (`tunnel=building_passage`) and ground-floor corridors (`indoor=yes`, `highway=corridor`) in the Seoul radar area, in `backend/src/main/resources/covered_paths_osm.txt` in the server repo (219 ways, 6.7 km, downloaded 2026-11-17). Made by `tools/fetch_covered_paths.py` there; run it again to refresh. Anything that may be underground or on an upper floor is left out.
- **Hand-made list**: `backend/src/main/resources/covered_paths_manual.txt` in the server repo, for covered paths missing from OpenStreetMap after checking them by hand. Same format; empty so far.
- **Matching**: a walk counts as covered only where it runs along a covered walkway (within 6 m and in the same direction, for at least 20 m). Crossing an arcade, crossing a road between two covered stretches, or walking past a building does not count. Building outlines are not used, so routes do not look drier than they are.
- **Checked on real data** (2026-11-17): on 9 ordinary Kakao walks in central Seoul nothing was marked; on walks Kakao planned along the longest mapped covered walkways, every walk that followed one was marked (e.g. 피마길, 석촌호수로12길), with the road crossings in between left open.
- The route detail credits the data: "지붕 있는 길 정보: 카카오, © OpenStreetMap 기여자".

## Indoor shortcuts

- A route step can be an indoor shortcut through a building, with the building's opening hours.
- Such a route is only offered when the building is known to be open at the departure time and still open when the traveller has walked through it. Closed or unknown opening hours: the route is left out of the results.
- The step shows "지붕 있음 · HH:mm까지 열림" (or "24시간 열림").
- **For now only the mock data has shortcuts**: "건물 통과 지름길" (open 07:00–23:00) and "상가 통과 지름길" (hours unknown, so it is never shown). Kakao's routes do not include shortcuts yet.

## Data sources and keys

| Source | Used for | Where the key goes |
|---|---|---|
| Kakao REST API | Place search and suggestions, walking and transit routes | Route server: environment variable `KAKAO_REST_API_KEY` |
| Kakao Maps SDK (Android, v2.15.2) | The map | App: `KAKAO_NATIVE_APP_KEY` in `secrets.properties` |
| KMA APIHub | Radar composites | Route server: environment variable `KMA_API_KEY` |
| OpenStreetMap (Overpass API) | Covered walkways, downloaded ahead of time | none |

The app's `secrets.properties` (not in version control; copy `secrets.example.properties`) holds `KAKAO_NATIVE_APP_KEY` and `RAINROUTE_BACKEND_URL`, the route server's address. A debug build uses `http://10.0.2.2:8082` when it is empty, which is the computer the emulator runs on; a phone needs the computer's address on the same Wi-Fi, and a release build needs HTTPS. The Kakao REST and KMA keys are no longer built into the app. In the Kakao developer console the Android platform must be registered with the package name `com.example.rainroute` and the key hash of the signing key, and the Kakao Map product must be switched on. The KMA key needs an approved application (활용신청) for the radar API.

## Still mock or limited

- Accounts, preferences and saved routes are kept on the phone (`LocalRainRouteStore`, SQLite), but the login itself is not: after the app is closed the user logs in again.
- The app needs the route server running. Without it a search says "경로 서버에 연결할 수 없습니다. 서버 실행 상태와 주소를 확인해 주세요."
- Indoor shortcuts exist only in the mock data.
- The hand-made covered-walkway list is empty.
- The Kakao map needs an ARM phone or ARM emulator (the SDK has no x86 libraries).

## Code map

| File | What is in it |
|---|---|
| `RainRouteApplication.kt`, `MainActivity.kt` | The repository, kept for the whole app process; the one Activity |
| `RainRouteApp.kt` | All app state and navigation: map, top buttons, panel, profile page |
| `ui/TopBar.kt` | The top buttons and the panel handle |
| `ui/SearchScreen.kt` | Search form, place suggestions, departure time steppers |
| `ui/ResultsScreen.kt`, `ui/RouteDetailScreen.kt`, `ui/SavedRoutesScreen.kt` | Results, route detail, saved routes |
| `ui/ProfileScreen.kt`, `ui/LoginScreen.kt` | Profile page and login page |
| `ui/Common.kt` | Shared labels, colours and time formats |
| `ui/map/RouteMap.kt` | The Kakao map and drawing the chosen route |
| `data/Models.kt`, `data/RainRouteRepository.kt` | Data types, the order of the routes (`rankRoutes`), and what the screens ask of the backend |
| `data/BackendRainRouteRepository.kt` | Search and place suggestions through the route server; accounts and saved routes through the local store |
| `data/LocalRainRouteStore.kt` | Accounts (salted PBKDF2 hashes), the rain setting and saved routes in SQLite |
| `data/RainRouteJson.kt` | The route server's JSON and the stored routes; the KMA credit text |
| `data/FakeRainRouteRepository.kt` | Mock data, accounts and saved routes, for the UI tests and for trying the app without the server |
| `data/IndoorShortcuts.kt` | The opening-hours rule for indoor shortcuts |
| `data/rain/Geo.kt` | A position, the error the screens show, and the line helpers of the mock data |
| Server repo | The rain engine, Kakao and KMA clients, covered walkways, `tools/fetch_covered_paths.py` |

## Tests

- Unit tests (`./gradlew :app:testDebugUnitTest`): the JSON sent to and read from the route server and stored for saved routes, indoor-shortcut opening hours, the stops of the rain slider and the order of the routes. The rain engine's tests (radar, cells removed by quality control, scoring, covered-walkway matching, building the route steps) are in the server repo: `./gradlew test` in `backend/`.
- UI tests (`app/src/androidTest`, run on a device or emulator): the whole flow with mock data and no map key, covering search, suggestions, time picker, results, route detail, folding the panel, login, saved routes, profile, the rain slider (dragged and set the way TalkBack does, and how it re-sorts the routes already found), covered steps and indoor shortcuts, and the source credit. `SettingsChangeTest` checks that dark mode, font size and the other usual setting changes do not restart the screen. `LocalRainRouteStoreTest` checks accounts, password hashes and saved routes in an in-memory database, and `BackendRainRouteRepositoryTest` checks the requests and the handling of answers and errors against a small test server.
