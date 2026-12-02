import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// App settings come from the environment or an untracked secrets.properties file. The
// Kakao REST and KMA keys are not here: they are the route server's.
val secrets = Properties().apply {
    val file = rootProject.file("secrets.properties")
    if (file.exists()) file.reader(Charsets.UTF_8).use { load(it) }
}
fun setting(name: String, default: String = ""): String {
    val value = providers.environmentVariable(name).orNull?.takeIf(String::isNotBlank)
        ?: secrets.getProperty(name)?.takeIf(String::isNotBlank)
        ?: default
    return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}

android {
    namespace = "com.example.rainroute"
    testBuildType = providers.gradleProperty("rainroute.testBuildType").orElse("debug").get()
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.rainroute"
        minSdk = 34
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "KAKAO_NATIVE_APP_KEY", setting("KAKAO_NATIVE_APP_KEY"))
        buildConfigField("String", "RAINROUTE_BACKEND_URL", setting("RAINROUTE_BACKEND_URL"))
        // Sent as X-RainRoute-Key when the route server is started with RAINROUTE_API_KEY.
        buildConfigField("String", "RAINROUTE_API_KEY", setting("RAINROUTE_API_KEY"))
    }

    buildTypes {
        // A debug build on the emulator reaches the route server on the same computer
        // at 10.0.2.2. A release build needs an HTTPS address.
        debug {
            buildConfigField("String", "RAINROUTE_BACKEND_URL", setting("RAINROUTE_BACKEND_URL", "http://10.0.2.2:8082"))
        }
        create("preview") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".preview"
            versionNameSuffix = "-preview"
            matchingFallbacks += "debug"
            // Kakao registers map keys against a package name; never use the live app's key here.
            buildConfigField("String", "KAKAO_NATIVE_APP_KEY", setting("RAINROUTE_PREVIEW_MAP_KEY"))
        }
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    sourceSets.getByName("preview").manifest.srcFile("src/debug/AndroidManifest.xml")
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.work)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.kakao.maps)
    testImplementation(libs.junit)
    // Android's own org.json is only a stub in JVM tests; RainRouteJson is tested with the real one.
    testImplementation(libs.json)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    add("previewImplementation", libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}