package com.example.rainroute

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.example.rainroute.data.Preferences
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
import kotlinx.coroutines.launch

// The screens that can be shown in the panel under the top bar.
enum class Screen { LOGIN, PROFILE, SEARCH, RESULTS, DETAIL, SAVED }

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
    var routes by remember { mutableStateOf(listOf<Route>()) }
    // The route that is open on the detail screen, and the search it came from
    // (a saved route brings its own).
    var selectedRoute by remember { mutableStateOf<Route?>(null) }
    var detailRequest by remember { mutableStateOf<SearchRequest?>(null) }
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
        screen = Screen.RESULTS
        searchNumber++
        val thisSearch = searchNumber
        scope.launch {
            isLoading = true
            errorMessage = null
            var found = listOf<Route>()
            var error: String? = null
            try {
                found = repository.findRoutes(newRequest)
            } catch (e: Exception) {
                error = "경로를 불러오지 못했습니다: ${e.message}"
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

    // The button of the function that is open in the panel.
    val selectedItem: TopItem? = when {
        !panelOpen -> null
        screen == Screen.PROFILE -> TopItem.PROFILE
        screen == Screen.SAVED -> TopItem.SAVED
        screen == Screen.DETAIL -> if (detailFrom == Screen.SAVED) TopItem.SAVED else TopItem.ROUTES
        screen == Screen.LOGIN -> when {
            loginForSaved -> TopItem.SAVED
            // "로그인하고 이 경로 저장" on a route.
            loginFrom == Screen.DETAIL -> if (detailFrom == Screen.SAVED) TopItem.SAVED else TopItem.ROUTES
            else -> TopItem.PROFILE
        }
        else -> TopItem.ROUTES
    }
    // A route is drawn on the map once the user has chosen it. Folding the panel
    // keeps it there, and so does logging in to save it.
    val showsRoute = screen == Screen.DETAIL || (screen == Screen.LOGIN && loginFrom == Screen.DETAIL)
    val routeOnMap = if (showsRoute) selectedRoute else null

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        // How much of the top of the map the buttons and the panel cover, in pixels.
        var coveredTop by remember { mutableIntStateOf(0) }
        // The panel leaves part of the map free, so a chosen route can be seen under it.
        val panelMaxHeight = maxHeight * (if (screen == Screen.DETAIL) 0.45f else 0.6f)

        RouteMap(
            route = routeOnMap,
            coveredTop = with(density) { coveredTop.toDp() },
            nativeAppKey = mapKey,
            modifier = Modifier.fillMaxSize()
        )

        // The profile and the login screen are pages of their own that cover the map.
        val accountPage = panelOpen && (screen == Screen.PROFILE || screen == Screen.LOGIN)
        if (!accountPage && repository is BackendRainRouteRepository) {
            RadarControl(
                replay = radarReplay,
                onReplayChange = { radarReplay = it },
                load = repository::radarPreview,
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
            )
        }

        if (!accountPage) Column(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { coveredTop = it.height }
                .padding(12.dp)
        ) {
            TopBar(
                selected = selectedItem,
                username = username,
                onSelect = { openFromTop(it) }
            )

            if (panelOpen) {
                Surface(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .fillMaxWidth()
                        .heightIn(max = panelMaxHeight),
                    shape = RoundedCornerShape(16.dp),
                    shadowElevation = 4.dp
                ) {
                    Column {
                        // The screen takes what is left after the handle under it.
                        Box(modifier = Modifier.weight(1f, fill = false)) {
                            when (screen) {
                                // These two are pages of their own, see below.
                                Screen.LOGIN, Screen.PROFILE -> Unit

                                Screen.SEARCH -> SearchScreen(
                                    form = searchForm,
                                    onFormChange = { searchForm = it },
                                    suggestPlaces = { query -> repository.suggestPlaces(query) },
                                    onSearch = { search() }
                                )

                                Screen.RESULTS -> {
                                    val currentRequest = request
                                    // Always in the order of the current setting, so moving the
                                    // slider on the profile page re-sorts the routes already found.
                                    val ranked = remember(routes, rainAvoidance) { rankRoutes(routes, rainAvoidance) }
                                    if (currentRequest != null) {
                                        ResultsScreen(
                                            request = currentRequest,
                                            routes = ranked,
                                            isLoading = isLoading,
                                            errorMessage = errorMessage,
                                            onSelectRoute = { route ->
                                                selectedRoute = route
                                                detailRequest = currentRequest
                                                detailFrom = Screen.RESULTS
                                                screen = Screen.DETAIL
                                            },
                                            onBack = { goBack() }
                                        )
                                    }
                                }

                                Screen.DETAIL -> {
                                    val route = selectedRoute
                                    val currentRequest = detailRequest
                                    if (route != null && currentRequest != null) {
                                        RouteDetailScreen(
                                            route = route,
                                            canSave = username.isNotEmpty(),
                                            onSave = { name ->
                                                val owner = username
                                                scope.launch {
                                                    repository.saveRoute(owner, name, currentRequest, route)
                                                    val routes = repository.getSavedRoutes(owner)
                                                    if (username == owner) {
                                                        savedRoutes = routes
                                                        Toast.makeText(context, "경로를 저장했습니다", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            },
                                            // Comes back to this route after logging in, so it can be saved.
                                            onLogin = { openLogin() },
                                            onBack = { goBack() }
                                        )
                                    }
                                }

                                Screen.SAVED -> SavedRoutesScreen(
                                    savedRoutes = savedRoutes,
                                    onOpen = { saved ->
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
                                            val routes = repository.getSavedRoutes(owner)
                                            if (username == owner) savedRoutes = routes
                                        }
                                    },
                                    onBack = { goBack() }
                                )
                            }
                        }
                        PanelHandle(onClick = { panelOpen = false })
                    }
                }
            }
        }

        if (accountPage) {
            // The map stays underneath, so it does not have to load again afterwards.
            Surface(modifier = Modifier.fillMaxSize()) {
                when (screen) {
                    Screen.LOGIN -> LoginScreen(
                        errorMessage = loginError,
                        isLoading = isLoggingIn,
                        onLogin = { name, password ->
                            signIn(name, "아이디 또는 비밀번호가 올바르지 않습니다.") {
                                repository.login(name, password)
                            }
                        },
                        onRegister = { name, password ->
                            signIn(name, "계정을 만들 수 없습니다. 다른 아이디를 사용해 보세요.") {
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
