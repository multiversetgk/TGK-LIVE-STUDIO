plugins {
    alias(libs.plugins.tgk.android.feature)
}

android {
    namespace = "com.tgk.studio.feature.settings"
}

dependencies {
    implementation(libs.androidx.activity.compose)
}
