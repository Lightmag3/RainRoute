package com.example.rainroute

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.Preferences
import com.example.rainroute.data.BackendRainRouteRepository
import com.example.rainroute.data.RainAvoidance
import com.example.rainroute.data.RainRouteRepository
import com.example.rainroute.data.Route
import com.example.rainroute.data.SavedRoute
import com.example.rainroute.data.SearchRequest
import com.example.rainroute.data.rain.RainRouteException
import com.example.rainroute.data.rain.Point
import com.example.rainroute.ui.LoginScreen
import com.example.rainroute.ui.ProfileScreen
import com.example.rainroute.ui.RadarControl
import com.example.rainroute.ui.ResultsScreen
import com.example.rainroute.ui.RouteResultsState
import com.example.rainroute.ui.RouteDetailScreen
import com.example.rainroute.ui.SavedRoutesScreen
import com.example.rainroute.ui.SearchForm
import com.example.rainroute.ui.SearchScreen
import com.example.rainroute.ui.AppTab
import com.example.rainroute.ui.TripNavigation
import com.example.rainroute.ui.TripLanding
import com.example.rainroute.ui.TripDock
import com.example.rainroute.ui.MapMasthead
import com.example.rainroute.ui.PlaceLabels
import com.example.rainroute.ui.PlannerDock
import com.example.rainroute.ui.SheetHeading
import com.example.rainroute.ui.SaveTripDialog
import com.example.rainroute.ui.tripName
import com.example.rainroute.ui.map.RouteMap
import com.example.rainroute.ui.seoulNow
import com.example.rainroute.ui.TimingDialog
import com.example.rainroute.commute.Commutes
import com.example.rainroute.ui.RainOverlay
import com.example.rainroute.ui.LocalAmbientMotion
import com.example.rainroute.ui.RadarState
import com.example.rainroute.ui.SheetHandle
import com.example.rainroute.ui.animationsEnabled
import com.example.rainroute.ui.settleIn
import kotlinx.coroutines.launch
import java.time.LocalDateTime

// The planner sheets and full-page destinations.
enum class Screen { HOME, LOGIN, PROFILE, SEARCH, RESULTS, DETAIL, SAVED }

private data class Itinerary(val route: Route, val request: SearchRequest, val departure: LocalDateTime?,
    val arrival: LocalDateTime?, val from: Screen, val savedId: Int? = null)

private data class ActiveTrip(val itinerary: Itinerary, val started: Long)

@Composable
fun RainRouteApp(
    repository: RainRouteRepository,
    modifier: Modifier = Modifier,
    // The Kakao native app key for the map. Tests pass an empty key to run without a map.
    mapKey: String = BuildConfig.KAKAO_NATIVE_APP_KEY,
    // Decoration that moves by itself: rain over the map, the pulse of a live reading.
    rainAnimation: Boolean = true
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var radarReplay by remember(repository) { mutableStateOf(false) }
    val radar = remember(repository) { RadarState() }

    // The app opens on the map with the panel folded away. `screen` is what the panel
    // shows when it is open; folding the panel does not forget it.
    var panelOpen by remember { mutableStateOf(false) }
    var screen by remember { mutableStateOf(Screen.HOME) }
    // Empty while nobody is logged in. Logging in is optional and is only needed
    // for the things that belong to an account (saved routes).
    var username by remember { mutableStateOf("") }
    // What is filled in on the search screen. It is kept here so that it is still
    // there after a visit to another screen, such as the login screen.
    var searchForm by remember { mutableStateOf(SearchForm()) }
    // Set on the profile screen. An account keeps it for next time; a guest has it
    // only while the app is open.
    var rainAvoidance by remember { mutableStateOf(Preferences().rainAvoidance) }
    // The last search, and the routes it found.
    var results by remember { mutableStateOf<RouteResultsState?>(null) }
    // The route that is open on the detail screen, and the search it came from
    // (a saved route brings its own).
    var itinerary by remember { mutableStateOf<Itinerary?>(null) }
    var lastPlanTrip by remember { mutableStateOf<Itinerary?>(null) }
    var activeTrip by remember { mutableStateOf<ActiveTrip?>(null) }
    var justSaved by remember { mutableStateOf<Itinerary?>(null) }
    var naming by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var compareDepartures by remember { mutableStateOf(false) }
    // Where the route search was left (the form or the list of results), so that
    // 길찾기 can carry on there after a visit to another function.
    var routeScreen by remember { mutableStateOf(Screen.SEARCH) }
    var savedRoutes by remember { mutableStateOf(listOf<SavedRoute>()) }
    var libraryLoading by remember { mutableStateOf(false) }
    var libraryError by remember { mutableStateOf<String?>(null) }
    var libraryRevision by remember { mutableIntStateOf(0) }
    // Counts the searches, so a slow older search cannot overwrite a newer one.
    var searchNumber by remember { mutableIntStateOf(0) }
    // The login screen: what the panel showed before it and whether the panel was
    // open, and whether a successful login should continue to the saved routes.
    var loginFrom by remember { mutableStateOf(Screen.SEARCH) }
    var loginFromOpen by remember { mutableStateOf(false) }
    var loginForSaved by remember { mutableStateOf(false) }
    var loginToSaveTrip by remember { mutableStateOf(false) }
    var isLoggingIn by remember { mutableStateOf(false) }
    var loginError by remember { mutableStateOf<String?>(null) }

    // Shows a screen in the panel. Null folds the panel away, so only the map is left.
    fun show(target: Screen?) {
        if (target != null) {
            screen = target
            panelOpen = true
        } else {
            panelOpen = false
            screen = Screen.HOME
        }
    }

    // Called before another function takes over the panel.
    fun keepRouteSearch() {
        if (screen == Screen.SEARCH || screen == Screen.RESULTS) routeScreen = screen
        if (screen == Screen.DETAIL && itinerary?.from == Screen.RESULTS) {
            lastPlanTrip = itinerary
            routeScreen = Screen.DETAIL
        }
    }

    fun openItinerary(trip: Itinerary) {
        itinerary = trip
        show(Screen.DETAIL)
        keepRouteSearch()
    }

    fun loadSavedRoutes() {
        val owner = username
        val revision = ++libraryRevision
        libraryLoading = true
        libraryError = null
        scope.launch {
            try {
                val routes = repository.getSavedRoutes(owner)
                if (username == owner && revision == libraryRevision) savedRoutes = routes
            } catch (e: android.database.sqlite.SQLiteException) {
                android.util.Log.e("RainRoute", "Could not read saved routes", e)
                if (username == owner && revision == libraryRevision) libraryError = "Couldn’t load the routes saved on this phone."
            } finally {
                if (username == owner && revision == libraryRevision) libraryLoading = false
            }
        }
    }

    fun editSavedRoutes(failure: String, edit: suspend (String) -> Unit) {
        val owner = username
        scope.launch {
            try {
                edit(owner)
                if (username == owner) loadSavedRoutes()
            } catch (e: android.database.sqlite.SQLiteException) {
                android.util.Log.e("RainRoute", failure, e)
                if (username == owner) libraryError = failure
            }
        }
    }

    // forSaved: after logging in, carry on to the saved routes instead of going back.
    fun openLogin(forSaved: Boolean = false, toSaveTrip: Boolean = false) {
        if (screen != Screen.LOGIN) {
            keepRouteSearch()
            loginFrom = screen
            loginFromOpen = panelOpen
            loginError = null
        }
        loginForSaved = forSaved
        loginToSaveTrip = toSaveTrip
        show(Screen.LOGIN)
    }

    // Back to what was there before the login screen, with the panel open or folded.
    fun leaveLogin() {
        screen = loginFrom
        panelOpen = loginFromOpen
    }

    // Shared by "로그인" and "회원가입".
    fun signIn(name: String, failMessage: String, attempt: suspend () -> Boolean) {
        scope.launch {
            isLoggingIn = true
            loginError = null
            if (attempt()) {
                username = name
                Commutes.clearOtherOwner(context, name)
                rainAvoidance = repository.getPreferences(name).rainAvoidance
                loadSavedRoutes()
                // Carry on with what the user was doing before the login screen,
                // unless they have already gone somewhere else in the meantime.
                if (screen == Screen.LOGIN) {
                    if (loginForSaved) {
                        show(Screen.SAVED)
                    } else {
                        leaveLogin()
                        if (loginToSaveTrip && screen == Screen.DETAIL) naming = true
                    }
                }
            } else {
                loginError = failMessage
            }
            isLoggingIn = false
        }
    }

    fun logOut() {
        // Back to a guest. The profile screen stays open and now offers to log in.
        repository.logout()
        Commutes.clear(context)
        username = ""
        savedRoutes = listOf()
        libraryRevision++
        libraryLoading = false
        libraryError = null
        justSaved = null
        if (activeTrip?.itinerary?.from == Screen.SAVED) activeTrip = null
        if (itinerary?.from == Screen.SAVED) itinerary = null
        rainAvoidance = Preferences().rainAvoidance
    }

    fun changeRainAvoidance(level: RainAvoidance) {
        rainAvoidance = level
        val owner = username
        if (owner.isNotEmpty()) {
            scope.launch {
                repository.savePreferences(owner, Preferences(level))
            }
        }
    }

    fun search(query: SearchRequest, deadline: LocalDateTime?) {
        val now = seoulNow()
        val newRequest = query.copy(departure = query.departure?.takeIf { deadline == null && it.isAfter(now) })
        val pending = RouteResultsState(newRequest, now, deadline)
        results = pending
        compareDepartures = false
        show(Screen.RESULTS)
        routeScreen = Screen.RESULTS
        searchNumber++
        val thisSearch = searchNumber
        scope.launch {
            val completed = try {
                // /timing returns both the routes meeting the deadline and any better departures.
                val timed = deadline?.let { repository.timing(newRequest, it) }
                val found = timed?.routes ?: repository.findRoutes(newRequest)
                pending.copy(loading = false, routes = found, timing = timed)
            } catch (failure: RainRouteException) {
                pending.copy(loading = false, error = failure.message ?: "The route search failed.")
            }
            if (thisSearch == searchNumber) results = completed
        }
    }

    fun goBack() {
        when (screen) {
            Screen.LOGIN -> leaveLogin()
            Screen.RESULTS -> { show(Screen.SEARCH); routeScreen = Screen.SEARCH }
            Screen.DETAIL -> { show(itinerary?.from ?: Screen.RESULTS); keepRouteSearch() }
            // Search, saved routes and profile are the first screen of their
            // button, so Back from there folds the panel away.
            else -> show(null)
        }
    }

    fun openTab(tab: AppTab) {
        when (tab) {
            AppTab.PLAN -> {
                val underway = activeTrip
                val previous = lastPlanTrip
                when {
                    underway != null -> openItinerary(underway.itinerary)
                    panelOpen && screen == Screen.SEARCH -> { keepRouteSearch(); show(null) }
                    panelOpen && (screen == Screen.RESULTS || (screen == Screen.DETAIL && itinerary?.from == Screen.RESULTS)) -> {
                        show(Screen.SEARCH); routeScreen = Screen.SEARCH
                    }
                    screen == Screen.SEARCH || screen == Screen.RESULTS -> show(screen)
                    screen == Screen.DETAIL && itinerary?.from == Screen.RESULTS -> show(Screen.DETAIL)
                    routeScreen == Screen.DETAIL && previous != null -> openItinerary(previous)
                    else -> show(routeScreen)
                }
            }
            AppTab.SAVED -> {
                keepRouteSearch()
                if (username.isEmpty()) {
                    // Saved routes belong to an account: log in first, then open them.
                    openLogin(forSaved = true)
                } else {
                    loadSavedRoutes()
                    show(Screen.SAVED)
                }
            }
            AppTab.PROFILE -> {
                keepRouteSearch()
                show(Screen.PROFILE)
            }
        }
    }

    // What a folded sheet opens to: the trip on the map, the search that was left, or a new one.
    fun unfold() {
        val shown = if (screen == Screen.DETAIL) itinerary else activeTrip?.itinerary.takeIf { screen == Screen.HOME }
        when {
            shown != null -> openItinerary(shown)
            screen == Screen.RESULTS || screen == Screen.SEARCH -> panelOpen = true
            else -> show(Screen.SEARCH)
        }
    }

    BackHandler(enabled = panelOpen) {
        goBack()
    }
    // A route on the map with the panel folded: Back brings its details back first.
    // Otherwise, with the panel folded, Back leaves the app as usual.
    BackHandler(enabled = !panelOpen && (screen != Screen.HOME || activeTrip != null)) {
        val active = activeTrip
        if (screen == Screen.HOME && active != null) openItinerary(active.itinerary) else panelOpen = true
    }

    // A route is drawn on the map once the user has chosen it. Folding the panel
    // keeps it there, and so does logging in to save it.
    val trip = itinerary
    val underway = activeTrip
    val dock = when (screen) {
        Screen.DETAIL -> trip
        Screen.HOME -> underway?.itinerary
        else -> null
    }
    val routeOnMap = if (screen == Screen.DETAIL || !panelOpen) dock?.route else null
    val fullPage = panelOpen && (screen == Screen.SAVED || screen == Screen.PROFILE || screen == Screen.LOGIN)
    val density = LocalDensity.current
    val keyboardOpen = WindowInsets.ime.getBottom(density) > 0
    // The sheet answers to its handle: a swipe down folds it away to the map, a swipe up
    // (or a tap) opens it again. `pulling` only lights the handle while a finger is on it.
    var pulling by remember { mutableStateOf(false) }
    val handlePull = Modifier.pointerInput(Unit) {
        val far = 40.dp.toPx()
        var pulled = 0f
        detectVerticalDragGestures(
            onDragStart = { pulled = 0f; pulling = true },
            onDragEnd = {
                pulling = false
                if (panelOpen && pulled > far) panelOpen = false else if (!panelOpen && pulled < -far / 2) unfold()
            },
            onDragCancel = { pulling = false },
            onVerticalDrag = { change, amount -> change.consume(); pulled += amount }
        )
    }
    val handleTap = Modifier.pointerInput(Unit) { detectTapGestures { if (panelOpen) panelOpen = false else unfold() } }
    // The planner's three stages in order, so that new content comes in from the side it is on.
    val stage = when (screen) { Screen.RESULTS -> 1; Screen.DETAIL -> 2; else -> 0 }
    var lastStage by remember { mutableIntStateOf(0) }
    val forward = stage >= lastStage
    SideEffect { lastStage = stage }
    CompositionLocalProvider(LocalAmbientMotion provides (rainAnimation && animationsEnabled())) {
    Column(modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val mapVisible = !fullPage && (!panelOpen || (maxHeight >= 430.dp && !keyboardOpen))
            val sheetHeight = if (!mapVisible) maxHeight else maxHeight * when (screen) {
                Screen.RESULTS -> .76f
                Screen.DETAIL -> .72f
                else -> .69f
            }
            var sheetPixels by remember { mutableIntStateOf(0) }
            // The illustration can extend under the sheet corners; don't cover the live map attribution.
            val overlap = if (mapKey.isBlank()) 24.dp else 0.dp
            val mapHeight = if (mapVisible) (maxHeight - with(density) { sheetPixels.toDp() } + overlap)
                .coerceIn(1.dp, maxHeight.coerceAtLeast(1.dp)) else maxHeight
            RouteMap(
                route = routeOnMap,
                coveredTop = if (mapVisible) 60.dp else 0.dp,
                nativeAppKey = mapKey,
                modifier = Modifier.fillMaxWidth().height(mapHeight)
                    .then(if (mapVisible) Modifier else Modifier.clearAndSetSemantics { hideFromAccessibility() }),
                mapControls = !panelOpen && mapVisible,
                tripRequest = dock?.request.takeIf { routeOnMap != null }
            )
            val rainOnMap = if (routeOnMap != null) (routeOnMap.rainMinutes ?: 0) > 0
                else results?.routes.orEmpty().any { (it.rainMinutes ?: 0) > 0 }
            if (rainAnimation && mapVisible && rainOnMap) RainOverlay(Modifier.fillMaxWidth().height(mapHeight))
            if (mapVisible) MapMasthead {
                if (repository is BackendRainRouteRepository) RadarControl(
                    replay = radarReplay, onReplayChange = { radarReplay = it }, load = repository::radarPreview, state = radar
                )
            }
            val resultList = key(searchNumber, rainAvoidance) { rememberLazyListState() }
            val content: @Composable () -> Unit = {
                when (screen) {
                    Screen.HOME -> Unit
                    Screen.SEARCH -> SearchScreen(searchForm, { searchForm = it }, repository::suggestPlaces, onSearch = {
                        val form = searchForm
                        search(SearchRequest(origin = form.origin, destination = form.destination, departure = form.departure,
                            rainAvoidance = rainAvoidance, originPoint = form.originPoint, destinationPoint = form.destinationPoint,
                            radarReplay = radarReplay), form.arriveBy)
                    })
                    Screen.RESULTS -> results?.let { state ->
                        val query = state.request.copy(rainAvoidance = rainAvoidance)
                        fun openRoute(chosen: Route, request: SearchRequest, arrival: LocalDateTime? = null) {
                            openItinerary(Itinerary(chosen, request, request.departure ?: state.startedAt, arrival, Screen.RESULTS))
                        }
                        // Setting off from the list only fits a search for leaving now, with no trip under way.
                        val startNow: ((Route) -> Unit)? = if (underway != null || query.departure != null || state.arriveBy != null) null else { chosen ->
                            openRoute(chosen, query)
                            itinerary?.let { activeTrip = ActiveTrip(it, android.os.SystemClock.elapsedRealtime()) }
                        }
                        ResultsScreen(state, rainAvoidance, ::changeRainAvoidance, resultList,
                            onSelectRoute = { openRoute(it, query) }, onBack = ::goBack, onRetry = { search(state.request, state.arriveBy) },
                            onTiming = { compareDepartures = true }, onStart = startNow)
                        val cached = state.timing.takeIf { query == state.request }
                        if (compareDepartures) TimingDialog(query, repository, state.arriveBy, cached,
                            onDismiss = { compareDepartures = false }) { option ->
                            compareDepartures = false
                            openRoute(option.route, query.copy(departure = option.departure), option.arrival)
                        }
                    }
                    Screen.DETAIL -> if (trip != null) {
                        val stored = remember(trip, savedRoutes, justSaved) {
                            justSaved == trip || savedRoutes.any { it.id == trip.savedId ||
                                (it.route == trip.route && it.request == trip.request.copy(departure = trip.departure)) }
                        }
                        RouteDetailScreen(trip.route, trip.request, trip.departure, arrival = trip.arrival, saved = stored, onSave = {
                                saveError = null
                                if (username.isEmpty()) openLogin(toSaveTrip = true) else naming = true
                            }, repository = repository, travelStarted = underway?.takeIf { it.itinerary == trip }?.started,
                            otherTripActive = underway != null && underway.itinerary != trip,
                            onStart = {
                                if (underway != null) openItinerary(underway.itinerary)
                                else activeTrip = ActiveTrip(trip, android.os.SystemClock.elapsedRealtime())
                            }, onEnd = { activeTrip = null })
                    }
                    Screen.SAVED -> SavedRoutesScreen(
                        owner = username,
                        savedRoutes = savedRoutes,
                        loading = libraryLoading, error = libraryError, onReload = ::loadSavedRoutes,
                        onFindRoute = { show(Screen.SEARCH) },
                        onOpen = { saved ->
                            openItinerary(Itinerary(saved.route, saved.request, saved.request.departure, null, Screen.SAVED, saved.id))
                        },
                        onRename = { saved, newName ->
                            editSavedRoutes("Couldn’t rename this route.") { owner ->
                                repository.renameSavedRoute(owner, saved.id, newName)
                            }
                        },
                        onDelete = { saved ->
                            editSavedRoutes("Couldn’t delete this route.") { owner ->
                                repository.deleteSavedRoute(owner, saved.id)
                                if (username == owner && justSaved?.route == saved.route) justSaved = null
                                Commutes.clearForRoute(context, owner, saved.id)
                            }
                        },
                        onBack = { goBack() }
                    )
                    Screen.LOGIN -> LoginScreen(
                        reason = when {
                            loginToSaveTrip -> "Log in to save this trip"
                            loginForSaved -> "Your saved routes"
                            else -> "Welcome back"
                        },
                        showDemoHint = repository is com.example.rainroute.data.FakeRainRouteRepository,
                        errorMessage = loginError,
                        isLoading = isLoggingIn,
                        onLogin = { name, password ->
                            signIn(name, "Incorrect ID or password.") {
                                repository.login(name, password)
                            }
                        },
                        onRegister = { name, password ->
                            signIn(name, "Could not create the account. Try a different ID.") {
                                val created = repository.register(name, password)
                                if (created) {
                                    // A new account has no preferences yet, so it starts with
                                    // what the guest has already chosen on the profile screen.
                                    repository.savePreferences(name, Preferences(rainAvoidance))
                                }

                                created
                            }
                        },
                        onBack = { goBack() }
                    )

                    Screen.PROFILE -> ProfileScreen(
                        username = username,
                        onBack = { goBack() },
                        rainAvoidance = rainAvoidance,
                        onRainAvoidanceChange = { changeRainAvoidance(it) },
                        // Comes back to the profile after logging in.
                        onLogin = { openLogin() },
                        onLogout = { logOut() }
                    )
                }
            }
            if (fullPage) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.settleIn(screen, fromY = 14.dp)) { content() }
                }
            } else {
                val fitForm = panelOpen && screen == Screen.SEARCH && mapVisible
                val sheetSize = when {
                    fitForm -> Modifier.heightIn(max = sheetHeight)
                    panelOpen -> Modifier.height(sheetHeight)
                    else -> Modifier.heightIn(max = maxHeight * .6f)
                }
                Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth().then(sheetSize)
                    .onSizeChanged { sheetPixels = it.height }, color = MaterialTheme.colorScheme.background,
                    shape = RoundedCornerShape(topStart = if (mapVisible) 26.dp else 0.dp, topEnd = if (mapVisible) 26.dp else 0.dp),
                    shadowElevation = 6.dp) {
                    if (!panelOpen) Column {
                        SheetHandle(pulling, handlePull.then(handleTap))
                        // A folded sheet rises into place, whichever of the three it is.
                        Box(Modifier.settleIn(if (dock != null) Screen.DETAIL else screen, fromY = 14.dp)) {
                            if (dock != null) {
                                TripDock(dock.route, underway?.itinerary == dock) { openItinerary(dock) }
                            } else if (screen == Screen.RESULTS || screen == Screen.SEARCH) {
                                PlannerDock(
                                    journey = if (screen == Screen.RESULTS) results?.request?.let(PlaceLabels::journey)
                                        else listOf(PlaceLabels.stop(searchForm.origin, searchForm.originPoint),
                                            PlaceLabels.stop(searchForm.destination, searchForm.destinationPoint)).filter(String::isNotBlank).joinToString(" → "),
                                    results = screen == Screen.RESULTS, onResume = { panelOpen = true })
                            } else {
                                TripLanding(results?.request, radar.observation.takeIf { repository is BackendRainRouteRepository },
                                    onRadar = { radar.open = true }, onPlan = { show(Screen.SEARCH) }, onResume = { show(Screen.RESULTS) }, onExample = {
                                    searchForm = SearchForm("서울역", "강남역 2호선", Point(37.5547, 126.9707), Point(37.4979, 127.0276))
                                    show(Screen.SEARCH)
                                })
                            }
                        }
                    } else {
                        Column {
                            // The whole heading can be pulled; only the handle itself answers a tap.
                            Column(handlePull) {
                                SheetHandle(pulling, handleTap)
                                SheetHeading(when (screen) {
                                    Screen.RESULTS -> "02  /  COMPARE ROUTES"
                                    Screen.DETAIL -> if (underway != null && underway.itinerary == trip) "03  /  TRIP IN PROGRESS" else "03  /  ITINERARY"
                                    else -> "01  /  PLAN TRIP"
                                }, stage, onBack = ::goBack) { panelOpen = false }
                            }
                            // A stage comes in from the side it lies on: the next from the right, the one before from the left.
                            Box((if (fitForm) Modifier.weight(1f, fill = false) else Modifier.fillMaxSize())
                                .settleIn(screen, fromX = if (forward) 28.dp else (-28).dp)) { content() }
                        }
                    }
                }
            }
        }
        if (!keyboardOpen && !(panelOpen && screen == Screen.LOGIN)) {
            TripNavigation(when {
                panelOpen && screen == Screen.PROFILE -> AppTab.PROFILE
                panelOpen && (screen == Screen.SAVED ||
                    (screen == Screen.DETAIL && trip?.from == Screen.SAVED && underway?.itinerary != trip)) -> AppTab.SAVED
                else -> AppTab.PLAN
            }, username, ::openTab)
        }
    }
    }
    if (naming && screen == Screen.DETAIL && trip != null && username.isNotEmpty()) {
        SaveTripDialog(tripName(trip.route), saving, saveError, onDismiss = { if (!saving) naming = false }) { name ->
            if (!saving) {
                saving = true
                saveError = null
                val owner = username
                scope.launch {
                    try {
                        repository.saveRoute(owner, name, trip.request.copy(departure = trip.departure), trip.route)
                        justSaved = trip
                        naming = false
                        loadSavedRoutes()
                    } catch (failure: android.database.sqlite.SQLiteException) {
                        android.util.Log.e("RainRoute", "Could not save route", failure)
                        saveError = "Couldn’t save this route on your phone. Try again."
                    } finally {
                        saving = false
                    }
                }
            }
        }
    }
}
