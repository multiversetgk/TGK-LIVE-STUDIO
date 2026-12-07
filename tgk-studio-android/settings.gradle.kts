pluginManagement {
    includeBuild("build-logic")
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

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "TGK-STUDIO"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

// Application entry point
include(":app")

// Core infrastructure modules
include(":core")
include(":core-ui")
include(":core-media")
include(":core-audio")
include(":core-network")
include(":core-security")

// Clean Architecture layers
include(":domain")
include(":data")

// Platform & protocol integrations
include(":integrations-youtube")
include(":integrations-facebook")
include(":integrations-rtmp")

// Feature modules (strictly isolated — zero cross-feature dependencies)
include(":feature-home")
include(":feature-live-studio")
include(":feature-multistream")
include(":feature-audio")
include(":feature-video")
include(":feature-scenes")
include(":feature-overlays")
include(":feature-chat")
include(":feature-recordings")
include(":feature-analytics")
include(":feature-settings")
