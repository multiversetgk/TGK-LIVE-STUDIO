plugins {
    alias(libs.plugins.tgk.android.library)
    alias(libs.plugins.tgk.android.hilt)
}

android {
    namespace = "com.tgk.studio.integrations.facebook"
}

dependencies {
    implementation(projects.core)
    implementation(projects.coreNetwork)
    implementation(projects.coreSecurity)
    implementation(projects.domain)
    implementation(libs.appauth)
    implementation(libs.bundles.networking)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.bundles.testing.unit)
    testImplementation(libs.okhttp.mockwebserver)
}
