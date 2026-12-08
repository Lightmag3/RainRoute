package com.example.rainroute

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.rainroute.data.RainRouteRepository
import com.example.rainroute.travel.DeviceTravel
import com.example.rainroute.ui.StartScreen
import com.example.rainroute.ui.theme.RainRouteTheme

class MainActivity : ComponentActivity() {

    // Kept by the Application for the whole app process (see RainRouteApplication).
    private val repository: RainRouteRepository
        get() = (application as RainRouteApplication).repository

    // Without the local network permission every search fails as if the server were down,
    // so a refusal is explained.
    private val localNetworkRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) {
            Toast.makeText(
                this,
                "Allow local network access in Settings so RainRoute can reach the route server.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    // Asked when a trip starts: where the phone is, to follow the trip, and notifications, to
    // warn about rain ahead. Whatever the answer, the trip goes on.
    private val tripRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        travel.permissionAnswered()
    }

    private val travel: DeviceTravel by lazy {
        DeviceTravel(this) { location ->
            fun missing(permission: String) = checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED
            val wanted = buildList {
                // Precise and approximate are asked for together, as Android requires.
                if (location && missing(Manifest.permission.ACCESS_FINE_LOCATION)) {
                    add(Manifest.permission.ACCESS_FINE_LOCATION)
                    add(Manifest.permission.ACCESS_COARSE_LOCATION)
                }
                if (missing(Manifest.permission.POST_NOTIFICATIONS)) add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (wanted.isNotEmpty()) tripRequest.launch(wanted.toTypedArray())
        }
    }

    override fun onResume() {
        super.onResume()
        // Location may have been allowed or taken away in Settings meanwhile.
        travel.permissionAnswered()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestDebugNetworkPermission()
        enableEdgeToEdge()
        setContent {
            RainRouteTheme {
                // Shown once when the app opens, not again when the screen is made anew.
                var starting by rememberSaveable { mutableStateOf(true) }
                Box(Modifier.fillMaxSize()) {
                    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                        RainRouteApp(
                            repository = repository,
                            travel = travel,
                            modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding).imePadding()
                        )
                    }
                    if (starting) StartScreen(onFinished = { starting = false })
                }
            }
        }
    }

    // The screen handles dark mode itself (configChanges in the manifest) instead of being made
    // again, so the status and navigation bar icons are set again for the new theme here.
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        enableEdgeToEdge()
    }

    // A debug build talks to the route server on the developer's machine over plain HTTP.
    // From Android 17 (API 37) that needs the local network permission.
    private fun requestDebugNetworkPermission() {
        if (!BuildConfig.DEBUG || Build.VERSION.SDK_INT < 37) return
        if (checkSelfPermission(LOCAL_NETWORK_PERMISSION) == PackageManager.PERMISSION_GRANTED) return
        val url = BuildConfig.RAINROUTE_BACKEND_URL.trim()
        if (url.startsWith("http://", ignoreCase = true)) {
            localNetworkRequest.launch(LOCAL_NETWORK_PERMISSION)
        }
    }

    private companion object {
        const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
    }
}
