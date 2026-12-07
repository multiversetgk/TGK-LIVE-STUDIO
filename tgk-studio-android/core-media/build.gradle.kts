plugins {
    alias(libs.plugins.tgk.android.library)
    alias(libs.plugins.tgk.android.hilt)
}

android {
    namespace = "com.tgk.studio.core.media"
}

dependencies {
    // Strictly UI-free: no Compose dependencies permitted in core-media
    implementation(projects.core)
    implementation(projects.domain)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.video)
    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.media3.muxer)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.bundles.testing.unit)
}
