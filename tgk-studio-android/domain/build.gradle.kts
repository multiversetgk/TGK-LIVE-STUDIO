plugins {
    alias(libs.plugins.tgk.jvm.library)
}

dependencies {
    implementation(projects.core)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.javax.inject)

    testImplementation(libs.bundles.testing.unit)
}
