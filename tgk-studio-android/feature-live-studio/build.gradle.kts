plugins {
    alias(libs.plugins.tgk.android.feature)
}

android {
    namespace = "com.tgk.studio.feature.livestudio"
}

dependencies {
    implementation(libs.androidx.activity.compose)
    implementation(libs.okhttp)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
}
