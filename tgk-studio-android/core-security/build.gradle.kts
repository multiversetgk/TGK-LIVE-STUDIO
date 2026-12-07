plugins {
    alias(libs.plugins.tgk.android.library)
    alias(libs.plugins.tgk.android.hilt)
}

android {
    namespace = "com.tgk.studio.core.security"
}

dependencies {
    implementation(projects.core)
    implementation(projects.domain)
    implementation(libs.androidx.core.ktx)
    implementation(libs.google.tink.android)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.bundles.testing.unit)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
