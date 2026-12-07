plugins {
    alias(libs.plugins.tgk.android.library)
    alias(libs.plugins.tgk.android.hilt)
}

android {
    namespace = "com.tgk.studio.core.audio"
}

dependencies {
    // Strictly UI-free: no Compose dependencies permitted in core-audio
    implementation(projects.core)
    implementation(projects.domain)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.bundles.testing.unit)
}
