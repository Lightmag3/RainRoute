package com.example.rainroute

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.Preferences
import com.example.rainroute.data.RadarPreview
import com.example.rainroute.data.BackendRainRouteRepository
import com.example.rainroute.data.RainAvoidance
import com.example.rainroute.data.RainRouteRepository
import com.example.rainroute.data.Route
import com.example.rainroute.data.SavedRoute
import com.example.rainroute.data.SearchRequest
import com.example.rainroute.data.rain.RainRouteException
import com.example.rainroute.ui.LoginScreen
import com.example.rainroute.ui.PanelHandle
import com.example.rainroute.ui.ProfileScreen
import com.example.rainroute.ui.RadarControl
import com.example.rainroute.ui.ResultsScreen
import com.example.rainroute.ui.RouteResultsState
import com.example.rainroute.ui.RouteDetailScreen
import com.example.rainroute.ui.SavedRoutesScreen
import com.example.rainroute.ui.SearchForm
import com.example.rainroute.ui.SearchScreen
import com.example.rainroute.ui.TopBar
import com.example.rainroute.ui.TopItem
import com.example.rainroute.ui.map.RouteMap
import com.example.rainroute.ui.seoulNow
import com.example.rainroute.ui.TimingDialog
import com.example.rainroute.commute.Commutes
import com.example.rainroute.ui.weatherLabel
import com.example.rainroute.ui.RainOverlay
import kotlinx.coroutines.launch
import java.time.LocalDateTime

// The screens that can be shown in the panel under the top bar.
enum class Screen { LOGIN, PROFILE, SEARCH, RESULTS, DETAIL, SAVED }

// The layout follows a map app: the map fills the screen, the functions are buttons
// that float over the top of it, and each function opens in a panel under them.
@Composable
fun RainRouteApp(
    repository: RainRouteRepository,
    modifier: Modifier = Modifier,
    // The Kakao native app key for the map. Tests pass an empty key to run without a map.
    mapKey: String = BuildConfig.KAKAO_NATIVE_APP_KEY,
    rainAnimation: Boolean = true
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var radarReplay by remember(repository) { mutableStateOf(false) }
    var observation by remember(repository) { mutableStateOf<RadarPreview?>(null) }

    // The app opens on the map with the panel folded away. `screen` is what the panel
    // shows when it is open; folding the panel does not forget it.
    var panelOpen by remember { mutableStateOf(false) }
    var screen by remember { mutableStateOf(Screen.SEARCH) }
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
    var selectedRoute by remember { mutableStateOf<Route?>(null) }
    var detailRequest by remember { mutableStateOf<SearchRequest?>(null) }
    var optionArrival by remember { mutableStateOf<LocalDateTime?>(null) }
    var travelStarted by remember { mutableStateOf<Long?>(null) }
    var compareDepartures by remember { mutableStateOf(false) }
    // Where the route search was left (the form or the list of results), so that
    // 길찾기 can carry on there after a visit to another function.
    var routeScreen by remember { mutableStateOf(Screen.SEARCH) }
    var savedRoutes by remember { mutableStateOf(listOf<SavedRoute>()) }
    // Counts the searches, so a slow older search cannot overwrite a newer one.
    var searchNumber by remember { mutableIntStateOf(0) }
    // Where Back goes from the route detail screen (results or saved routes).
    var detailFrom by remember { mutableStateOf(Screen.RESULTS) }
    // The login screen: what the panel showed before it and whether the panel was
    // open, and whether a successful login should continue to the saved routes.
    var loginFrom by remember { mutableStateOf(Screen.SEARCH) }
    var loginFromOpen by remember { mutableStateOf(false) }
    var loginForSaved by remember { mutableStateOf(false) }
    var isLoggingIn by remember { mutableStateOf(false) }
    var loginError by remember { mutableStateOf<String?>(null) }

    // Shows a screen in the panel. Null folds the panel away, so only the map is left.
    fun show(target: Screen?) {
        if (target != null) {
            screen = target
            panelOpen = true
        } else {
            panelOpen = false
            // The login screen is finished once it is left, so the panel starts
            // again at the route search the next time it is opened.
            if (screen == Screen.LOGIN) {
                screen = Screen.SEARCH
            }
        }
    }

    // Called before another function takes over the panel.
    fun keepRouteSearch() {
        if (screen == Screen.SEARCH) routeScreen = Screen.SEARCH
        if (screen == Screen.RESULTS || (screen == Screen.DETAIL && detailFrom == Screen.RESULTS)) {
            routeScreen = Screen.RESULTS
        }
    }

    fun loadSavedRoutes() {
        val owner = username
        scope.launch {
            val routes = repository.getSavedRoutes(owner)
            if (username == owner) savedRoutes = routes
        }
    }

    // forSaved: after logging in, carry on to the saved routes instead of going back.
    fun openLogin(forSaved: Boolean = false) {
        if (screen != Screen.LOGIN) {
            keepRouteSearch()
            loginFrom = screen
            loginFromOpen = panelOpen
            loginError = null
        }
        loginForSaved = forSaved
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
                // Carry on with what the user was doing before the login screen,
                // unless they have already gone somewhere else in the meantime.
                if (screen == Screen.LOGIN) {
                    if (loginForSaved) {
                        savedRoutes = repository.getSavedRoutes(name)
                        show(Screen.SAVED)
                    } else {
                        leaveLogin()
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
        screen = Screen.RESULTS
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
            Screen.RESULTS -> screen = Screen.SEARCH
            Screen.DETAIL -> screen = detailFrom
            // Search, saved routes and profile are the first screen of their
            // button, so Back from there folds the panel away.
            else -> show(null)
        }
    }

    fun openFromTop(item: TopItem) {
        when (item) {
            TopItem.ROUTES -> {
                val inRouteSearch = screen == Screen.SEARCH || screen == Screen.RESULTS ||
                    (screen == Screen.DETAIL && detailFrom == Screen.RESULTS)
                when {
                    !panelOpen && screen == Screen.DETAIL -> show(Screen.DETAIL)
                    inRouteSearch -> show(screen)
                    // Logging in to save a found route, and changing one's mind.
                    screen == Screen.LOGIN && loginFrom == Screen.DETAIL && detailFrom == Screen.RESULTS ->
                        show(Screen.DETAIL)
                    // Carry on where the route search was left.
                    else -> show(routeScreen)
                }
            }
            TopItem.SAVED -> {
                keepRouteSearch()
                if (username.isEmpty()) {
                    // Saved routes belong to an account: log in first, then open them.
                    openLogin(forSaved = true)
                } else {
                    loadSavedRoutes()
                    show(Screen.SAVED)
                }
            }
            TopItem.PROFILE -> {
                keepRouteSearch()
                show(Screen.PROFILE)
            }
        }
    }

    BackHandler(enabled = panelOpen) {
        goBack()
    }
    // A route on the map with the panel folded: Back brings its details back first.
    // Otherwise, with the panel folded, Back leaves the app as usual.
    BackHandler(enabled = !panelOpen && screen == Screen.DETAIL) {
        panelOpen = true
    }

    // A route is drawn on the map once the user has chosen it. Folding the panel
    // keeps it there, and so does logging in to save it.
    val showsRoute = screen == Screen.DETAIL || (screen == Screen.LOGIN && loginFrom == Screen.DETAIL)
    val routeOnMap = if (showsRoute) selectedRoute else null

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val accountPage = panelOpen && (screen == Screen.PROFILE || screen == Screen.LOGIN)
        val panelMaxHeight = maxHeight * when (screen) {
            Screen.RESULTS -> .68f
            Screen.DETAIL -> .55f
            else -> .6f
        }
        val density = LocalDensity.current
        var coveredTop by remember { mutableIntStateOf(0) }
        RouteMap(
            route = routeOnMap,
            coveredTop = with(density) { coveredTop.toDp() },
            nativeAppKey = mapKey,
            modifier = Modifier.fillMaxSize()
        )
        val rainOnMap = if (routeOnMap != null) (routeOnMap.rainMinutes ?: 0) > 0
            else results?.routes.orEmpty().any { (it.rainMinutes ?: 0) > 0 }
        if (rainAnimation && !accountPage && rainOnMap) RainOverlay()
        if (!accountPage && repository is BackendRainRouteRepository) {
            RadarControl(replay = radarReplay, onReplayChange = { radarReplay = it }, load = repository::radarPreview,
                modifier = Modifier.align(Alignment.BottomEnd).padding(start = 12.dp, end = 12.dp, bottom = 42.dp),
                onObservation = { observation = it })
        }
        val route = selectedRoute
        val currentRequest = detailRequest
        val departure = currentRequest?.departure ?: if (detailFrom == Screen.RESULTS) results?.startedAt else null
        val resultList = key(searchNumber, rainAvoidance) { rememberLazyListState() }
        val content: @Composable () -> Unit = {
            when (screen) {
                Screen.SEARCH -> SearchScreen(searchForm, { searchForm = it }, repository::suggestPlaces, onSearch = {
                    val form = searchForm
                    search(SearchRequest(origin = form.origin, destination = form.destination, departure = form.departure,
                        rainAvoidance = rainAvoidance, originPoint = form.originPoint, destinationPoint = form.destinationPoint,
                        radarReplay = radarReplay), form.arriveBy)
                })
                Screen.RESULTS -> results?.let { state ->
                    val query = state.request.copy(rainAvoidance = rainAvoidance)
                    fun openRoute(chosen: Route, trip: SearchRequest, arrival: LocalDateTime? = null) {
                        selectedRoute = chosen
                        detailRequest = trip
                        optionArrival = arrival
                        travelStarted = null
                        detailFrom = Screen.RESULTS
                        screen = Screen.DETAIL
                    }
                    ResultsScreen(state, rainAvoidance, ::changeRainAvoidance, resultList,
                        onSelectRoute = { openRoute(it, query) }, onBack = ::goBack, onRetry = { search(state.request, state.arriveBy) },
                        onTiming = { compareDepartures = true }, weather = observation?.takeIf { it.replay == query.radarReplay }?.weatherLabel())
                    val cached = state.timing.takeIf { query == state.request }
                    if (compareDepartures) TimingDialog(query, repository, state.arriveBy, cached,
                        onDismiss = { compareDepartures = false }) { option ->
                        compareDepartures = false
                        openRoute(option.route, query.copy(departure = option.departure), option.arrival)
                    }
                }
                Screen.DETAIL -> if (route != null && currentRequest != null) {
                    RouteDetailScreen(route, currentRequest, departure, username.isNotEmpty(), onSave = { name ->
                        val owner = username
                        scope.launch {
                            repository.saveRoute(owner, name, currentRequest.copy(departure = departure), route)
                            val refreshed = repository.getSavedRoutes(owner)
                            if (username == owner) {
                                savedRoutes = refreshed
                                Toast.makeText(context, "Route saved", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }, onLogin = { openLogin() }, onBack = ::goBack, repository = repository, travelStarted = travelStarted,
                        onTravelStart = { travelStarted = it }, arrival = optionArrival)
                }
                Screen.SAVED -> SavedRoutesScreen(
                    owner = username,
                    savedRoutes = savedRoutes,
                    onFindRoute = { show(Screen.SEARCH) },
                    onOpen = { saved ->
                        optionArrival = null
                        travelStarted = null
                        detailRequest = saved.request
                        selectedRoute = saved.route
                        detailFrom = Screen.SAVED
                        screen = Screen.DETAIL
                    },
                    onRename = { saved, newName ->
                        val owner = username
                        scope.launch {
                            repository.renameSavedRoute(owner, saved.id, newName)
                            val routes = repository.getSavedRoutes(owner)
                            if (username == owner) savedRoutes = routes
                        }
                    },
                    onDelete = { saved ->
                        val owner = username
                        scope.launch {
                            repository.deleteSavedRoute(owner, saved.id)
                            Commutes.clearForRoute(context, owner, saved.id)
                            val routes = repository.getSavedRoutes(owner)
                            if (username == owner) savedRoutes = routes
                        }
                    },
                    onBack = { goBack() }
                )
                Screen.LOGIN -> LoginScreen(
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
        if (accountPage) {
            Surface(Modifier.fillMaxSize(), content = content)
        } else {
            Column(Modifier.fillMaxWidth().onSizeChanged { coveredTop = it.height }.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val selected = when {
                    !panelOpen -> null
                    screen == Screen.SAVED || (screen == Screen.DETAIL && detailFrom == Screen.SAVED) -> TopItem.SAVED
                    else -> TopItem.ROUTES
                }
                TopBar(selected, username, ::openFromTop, resumeItinerary = !panelOpen && screen == Screen.DETAIL)
                if (panelOpen) Surface(modifier = Modifier.fillMaxWidth().heightIn(max = panelMaxHeight),
                    shape = RoundedCornerShape(24.dp), shadowElevation = 8.dp) {
                    Column {
                        Box(Modifier.weight(1f, fill = false)) { content() }
                        PanelHandle(onClick = { panelOpen = false })
                    }
                }
            }
        }
    }
}
