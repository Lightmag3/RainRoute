package com.example.rainroute

import android.app.Application
import com.example.rainroute.data.BackendRainRouteRepository
import com.example.rainroute.data.RainRouteRepository

// One repository for the whole app process: one database helper and one logged-in account
// in the local store. What the screens show (the login, the search) is Compose state in
// RainRouteApp; it survives the setting changes listed in the manifest's configChanges,
// not other times Android makes the Activity again.
class RainRouteApplication : Application() {

    // Routes and rain come from the route server (RAINROUTE_BACKEND_URL); accounts and saved
    // routes are kept on the phone. Use FakeRainRouteRepository() for offline mock data.
    val repository: RainRouteRepository by lazy {
        BackendRainRouteRepository(this, BuildConfig.RAINROUTE_BACKEND_URL, apiKey = BuildConfig.RAINROUTE_API_KEY)
    }
}
