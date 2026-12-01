package com.example.rainroute

import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import com.example.rainroute.data.RainRouteRepository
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestDebugNetworkPermission()
        enableEdgeToEdge()
        setContent {
            RainRouteTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    RainRouteApp(
                        repository = repository,
                        modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding).imePadding()
                    )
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
