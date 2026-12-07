plugins {
    alias(libs.plugins.tgk.android.library)
    alias(libs.plugins.tgk.android.hilt)
}

android {
    namespace = "com.tgk.studio.integrations.rtmp"
}

dependencies {
    implementation(projects.core)
    implementation(projects.coreSecurity)
    implementation(projects.coreMedia)
    implementation(projects.coreAudio)
    implementation(projects.domain)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.bundles.testing.unit)
}
