import java.util.Properties

plugins {
    alias(libs.plugins.tgk.android.application)
    alias(libs.plugins.tgk.android.compose)
    alias(libs.plugins.tgk.android.hilt)
}

val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        keystorePropsFile.inputStream().use { load(it) }
    }
}

fun signingProp(envName: String, propName: String): String? =
    System.getenv(envName)?.takeIf { it.isNotBlank() }
        ?: keystoreProps.getProperty(propName)?.takeIf { it.isNotBlank() }

val releaseKeystorePath = signingProp("TGK_KEYSTORE_PATH", "storeFile")
val releaseStorePassword = signingProp("TGK_KEYSTORE_PASSWORD", "storePassword")
val releaseKeyAlias = signingProp("TGK_KEY_ALIAS", "keyAlias")
val releaseKeyPassword = signingProp("TGK_KEY_PASSWORD", "keyPassword")
val hasReleaseSigning = !releaseKeystorePath.isNullOrBlank() &&
    !releaseStorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()

android {
    namespace = "com.tgk.studio"

    defaultConfig {
        applicationId = "com.tgk.studio"
        versionCode = System.getenv("TGK_VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = System.getenv("TGK_VERSION_NAME")?.takeIf { it.isNotBlank() } ?: "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Lighter APK: every current gaming phone is arm64; skip the unused 32-bit/x86 native libraries.
        ndk { abiFilters += "arm64-v8a" }

        // PKCE OAuth redirect scheme injected at build time — never embed OAuth client secrets in APK
        // Must equal the scheme of the redirect URIs the app uses (Google's Android OAuth client type
        // only accepts the package name as scheme), otherwise the browser can never hand control back.
        manifestPlaceholders["appAuthRedirectScheme"] = "com.tgk.studio"
        // Public OAuth client id of the Google Cloud "Android" client (no secret involved).
        // Set -PYOUTUBE_ANDROID_CLIENT_ID=... or the YOUTUBE_ANDROID_CLIENT_ID env var / CI variable.
        // Built-in default = TGK Studio's own public Android client (project tgk-studio, package com.tgk.studio,
        // debug SHA-1). It is an identifier, not a secret. Property/env var (or PROFILE -> Login setup) override it.
        manifestPlaceholders["youtubeAndroidClientId"] =
            (findProperty("YOUTUBE_ANDROID_CLIENT_ID") as String?)?.trim()?.takeIf { it.isNotBlank() }
                ?: System.getenv("YOUTUBE_ANDROID_CLIENT_ID")?.trim()?.takeIf { it.isNotBlank() }
                ?: "611126683667-6t4fk9j2pedcd2nqmavem0co9pritni2.apps.googleusercontent.com"
        // Public Meta App ID (not the secret). Prefixed with "id" so aapt never parses a long numeric
        // string as an integer; the app strips the prefix again. Blank => Facebook login reports "not configured".
        val facebookAppId = ((findProperty("FACEBOOK_APP_ID") as String?)?.takeIf { it.isNotBlank() }
            ?: System.getenv("FACEBOOK_APP_ID").orEmpty()).trim()
        manifestPlaceholders["facebookAppId"] = if (facebookAppId.isBlank()) "" else "id$facebookAppId"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        // Fixed, intentionally public DEBUG key (NOT the release key). A stable key means every test APK
        // has the same SHA-1 (needed to register the Google OAuth Android client) and installs as an
        // update over the previous one instead of failing with a signature conflict.
        create("tgkDebug") {
            storeFile = file("tgk-debug.keystore")
            storePassword = "tgkdebug1"
            keyAlias = "tgkdebug"
            keyPassword = "tgkdebug1"
        }
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseKeystorePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
                enableV4Signing = true
            }
        }
    }

    buildTypes {
        debug {
            // Same package as release (com.tgk.studio): the Google/Meta OAuth clients are registered for it.
            versionNameSuffix = "-debug"
            signingConfig = signingConfigs.getByName("tgkDebug")
            isMinifyEnabled = false
        }
        release {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(projects.core)
    implementation(projects.coreUi)
    implementation(projects.coreMedia)
    implementation(projects.coreAudio)
    implementation(projects.coreNetwork)
    implementation(projects.coreSecurity)
    implementation(projects.domain)
    implementation(projects.data)
    implementation(libs.okhttp)
    implementation(projects.integrationsYoutube)
    implementation(projects.integrationsFacebook)
    implementation(projects.integrationsRtmp)
    implementation(libs.appauth)

    // Feature modules wired at the app navigation graph boundary
    implementation(projects.featureHome)
    implementation(projects.featureLiveStudio)
    implementation(projects.featureMultistream)
    implementation(projects.featureAudio)
    implementation(projects.featureVideo)
    implementation(projects.featureScenes)
    implementation(projects.featureOverlays)
    implementation(projects.featureChat)
    implementation(projects.featureAnalytics)
    implementation(projects.featureSettings)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.window)
    implementation(libs.androidx.camera.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.bundles.testing.unit)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
