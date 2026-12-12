plugins {
    alias(libs.plugins.tgk.android.feature)
}

android {
    namespace = "com.tgk.studio.feature.recordings"
}

dependencies {
    implementation(libs.androidx.core.ktx)
}
