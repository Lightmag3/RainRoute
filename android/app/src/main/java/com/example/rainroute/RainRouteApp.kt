package com.example.rainroute

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.Preferences
import com.example.rainroute.data.RadarPreview
import com.example.rainroute.data.BackendRainRouteRepository
import com.example.rainroute.data.RainAvoidance
import com.example.rainroute.data.RainRouteRepository
import com.example.rainroute.data.Route
import com.example.rainroute.data.SavedRoute
import com.example.rainroute.data.SearchRequest
import com.example.rainroute.data.rankRoutes
import com.example.rainroute.ui.LoginScreen
import com.example.rainroute.ui.PanelHandle
import com.example.rainroute.ui.ProfileScreen
import com.example.rainroute.ui.RadarControl
import com.example.rainroute.ui.ResultsScreen
import com.example.rainroute.ui.RouteDetailScreen
import com.example.rainroute.ui.SavedRoutesScreen
import com.example.rainroute.ui.SearchForm
import com.example.rainroute.ui.SearchScreen
import com.example.rainroute.ui.TopBar
import com.example.rainroute.ui.TopItem
import com.example.rainroute.ui.map.RouteMap
import com.example.rainroute.ui.seoulNow
import com.example.rainroute.ui.BackButton
import com.example.rainroute.ui.Umbrella
import com.example.rainroute.ui.rainAdvice
import com.example.rainroute.ui.tripClock
import com.example.rainroute.ui.tripName
import com.example.rainroute.ui.PlaceLabels
import com.example.rainroute.ui.TripCredit
import com.example.rainroute.ui.TimingDialog
import com.example.rainroute.commute.Commutes
import com.example.rainroute.ui.RouteLegend
import com.example.rainroute.ui.RoundButton
import com.example.rainroute.ui.weatherLabel
import com.example.rainroute.ui.map.RainOverlay
import kotlinx.coroutines.launch

// The screens that can be shown in the panel under the top bar.
enum class Screen { LOGIN, PROFILE, SEARCH, RESULTS, DETAIL, SAVED }

private val SheetShape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)

// The layout follows a map app: the map fills the screen, the functions are buttons
// that float over the top of it, and each function opens in a panel under them.
@Composable
fun RainRouteApp(
    repository: RainRouteRepository,
    modifier: Modifier = Modifier,
    // The Kakao native app key for the map. Tests pass an empty key to run without a map.
    mapKey: String = BuildConfig.KAKAO_NATIVE_APP_KEY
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
    var request by remember { mutableStateOf<SearchRequest?>(null) }
    var searchedAt by remember { mutableStateOf(seoulNow()) }
    var routes by remember { mutableStateOf(listOf<Route>()) }
    // The route that is open on the detail screen, and the search it came from
    // (a saved route brings its own).
    var selectedRoute by remember { mutableStateOf<Route?>(null) }
    var detailRequest by remember { mutableStateOf<SearchRequest?>(null) }
    var optionArrival by remember { mutableStateOf<java.time.LocalDateTime?>(null) }
    var travelStarted by remember { mutableStateOf<Long?>(null) }
    var compareDepartures by remember { mutableStateOf(false) }
    // Where the route search was left (the form or the list of results), so that
    // 길찾기 can carry on there after a visit to another function.
    var routeScreen by remember { mutableStateOf(Screen.SEARCH) }
    var savedRoutes by remember { mutableStateOf(listOf<SavedRoute>()) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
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

    fun search() {
        val form = searchForm
        val newRequest = SearchRequest(
            origin = form.origin,
            destination = form.destination,
            // A chosen time that has passed in the meantime means leaving now.
            departure = form.departure?.takeIf { it.isAfter(seoulNow()) },
            rainAvoidance = rainAvoidance,
            originPoint = form.originPoint,
            destinationPoint = form.destinationPoint,
            radarReplay = radarReplay
        )
        request = newRequest
        searchedAt = seoulNow()
        screen = Screen.RESULTS
        searchNumber++
        val thisSearch = searchNumber
        isLoading = true
        errorMessage = null
        scope.launch {
            var found = listOf<Route>()
            var error: String? = null
            try {
                found = repository.findRoutes(newRequest)
            } catch (e: Exception) {
                error = "Could not load routes: ${e.message}"
            }
            // The form stays filled in, so a second search can start while this one
            // is still running. Only the newest one shows its result.
            if (thisSearch == searchNumber) {
                routes = found
                errorMessage = error
                isLoading = false
            }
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
        val results = panelOpen && screen == Screen.RESULTS
        val detail = panelOpen && screen == Screen.DETAIL
        val folded = !panelOpen && screen == Screen.DETAIL
        val accountPage = panelOpen && screen in listOf(Screen.PROFILE, Screen.LOGIN, Screen.SAVED)
        val sheetHeight = when {
            detail -> maxHeight * .62f
            results -> maxHeight - (maxHeight * .23f).coerceIn(minOf(124.dp, maxHeight * .45f), maxHeight)
            else -> 0.dp
        }
        val mapHeight = maxHeight - sheetHeight + if (detail || results) 18.dp else 0.dp

        RouteMap(
            route = routeOnMap,
            coveredTop = if (folded) 90.dp else 0.dp,
            nativeAppKey = mapKey,
            compact = detail || results,
            modifier = Modifier.fillMaxWidth().height(mapHeight)
        )
        if ((results && !isLoading && errorMessage == null && routes.any { (it.rainMinutes ?: 0) > 0 }) ||
            ((detail || folded) && (selectedRoute?.rainMinutes ?: 0) > 0)) {
            RainOverlay(Modifier.fillMaxWidth().height(mapHeight))
        }
        if (!accountPage && (results || (!panelOpen && !folded))) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TopBar(if (results) TopItem.ROUTES else null, username, onSelect = {
                    if (results && it == TopItem.ROUTES) goBack() else openFromTop(it)
                }, request = if (results) request else null,
                    weather = observation?.takeIf { it.replay == request?.radarReplay }?.weatherLabel())
                if (!panelOpen && repository is BackendRainRouteRepository) {
                    RadarControl(replay = radarReplay, onReplayChange = { radarReplay = it }, load = repository::radarPreview,
                        onObservation = { observation = it })
                }
            }
        }
        if (!panelOpen && !folded) {
            Surface(onClick = { openFromTop(TopItem.ROUTES) },
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp),
                shape = RoundedCornerShape(20.dp), shadowElevation = 5.dp) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Umbrella(true)
                    Column(Modifier.weight(1f)) {
                        Text("Rain-aware routes in Seoul", style = MaterialTheme.typography.titleSmall)
                        Text("Compare trips by how much rain you’ll walk through.", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("→", color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (panelOpen && screen == Screen.SEARCH) {
            Surface(modifier = Modifier.fillMaxWidth().heightIn(max = maxHeight * .86f),
                shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp),
                color = MaterialTheme.colorScheme.background, shadowElevation = 6.dp) {
                SearchScreen(searchForm, { searchForm = it }, repository::suggestPlaces, { search() }, onBack = { goBack() })
            }
        }
        if (detail || folded) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BackButton { panelOpen = true; goBack() }
                    val trip = detailRequest
                    if (folded && trip != null) Surface(modifier = Modifier.weight(1f), shape = RoundedCornerShape(16.dp), shadowElevation = 2.dp) {
                        Text(PlaceLabels.journey(trip), Modifier.padding(10.dp),
                            style = MaterialTheme.typography.titleSmall)
                    }
                    if (folded) RoundButton("Saved routes", false, onClick = { openFromTop(TopItem.SAVED) }) {
                        Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_star), null)
                    }
                }
                if (folded) RouteLegend()
            }
        }
        val route = selectedRoute
        val currentRequest = detailRequest
        val departure = currentRequest?.departure ?: if (detailFrom == Screen.RESULTS) searchedAt else null
        if (folded && route != null) {
            Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), shape = SheetShape, shadowElevation = 6.dp) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${tripName(route)} · ${route.totalMinutes} min", style = MaterialTheme.typography.titleSmall)
                        val arrival = (optionArrival ?: departure?.plusMinutes(route.totalMinutes.toLong()))?.format(tripClock)
                        Text(rainAdvice(route) + (arrival?.let { " · Arrive $it" } ?: ""), style = MaterialTheme.typography.bodySmall)
                        route.rainSource?.let { TripCredit(it) }
                    }
                    Button(onClick = { panelOpen = true }) { Text("Show details") }
                }
            }
        }
        if (results || detail) Surface(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(sheetHeight),
            shape = SheetShape, color = MaterialTheme.colorScheme.background, shadowElevation = 6.dp
        ) {
            Column {
                PanelHandle(onClick = { panelOpen = false })
                if (results) {
                    val ranked = remember(routes, rainAvoidance) { rankRoutes(routes, rainAvoidance) }
                    val search = request?.copy(rainAvoidance = rainAvoidance)
                    fun openRoute(chosen: Route, trip: SearchRequest?, arrival: java.time.LocalDateTime? = null) {
                        selectedRoute = chosen
                        detailRequest = trip
                        optionArrival = arrival
                        travelStarted = null
                        detailFrom = Screen.RESULTS
                        screen = Screen.DETAIL
                    }
                    ResultsScreen(ranked, rainAvoidance, ::changeRainAvoidance, isLoading, errorMessage,
                        onTiming = { compareDepartures = true }) { openRoute(it, search) }
                    if (compareDepartures && search != null) TimingDialog(search, repository,
                        onDismiss = { compareDepartures = false }) { option ->
                        compareDepartures = false
                        openRoute(option.route, search.copy(departure = option.departure), option.arrival)
                    }
                } else if (route != null && currentRequest != null) {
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
                    }, onLogin = { openLogin() }, repository = repository, travelStarted = travelStarted,
                        onTravelStart = { travelStarted = it }, arrival = optionArrival)
                }
            }
        }
        if (accountPage) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                when (screen) {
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
                    else -> Unit
                }
            }
        }
    }
}
