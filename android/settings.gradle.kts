pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // The Kakao Maps SDK is only published in Kakao's own repository.
        maven {
            url = uri("https://devrepo.kakao.com/nexus/repository/kakaomap-releases/")
            content {
                includeGroup("com.kakao.maps.open")
            }
        }
    }
}

rootProject.name = "RainRoute"
include(":app")
 