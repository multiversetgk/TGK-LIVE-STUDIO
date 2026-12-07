plugins {
    alias(libs.plugins.tgk.android.library)
    alias(libs.plugins.tgk.android.compose)
}

android {
    namespace = "com.tgk.studio.core.ui"
}

dependencies {
    implementation(projects.core)
    implementation(projects.domain)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.collections.immutable)

    testImplementation(libs.bundles.testing.unit)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
