package com.example.rainroute

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import com.example.rainroute.data.LiveRainRouteRepository
import com.example.rainroute.data.RainRouteRepository
import com.example.rainroute.ui.theme.RainRouteTheme

class MainActivity : ComponentActivity() {

    // Real routes and rain analysis. Use FakeRainRouteRepository() for offline mock data.
    private val repository: RainRouteRepository by lazy {
        LiveRainRouteRepository(this, BuildConfig.KAKAO_REST_API_KEY, BuildConfig.KMA_API_KEY)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RainRouteTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    RainRouteApp(
                        repository = repository,
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }
}
