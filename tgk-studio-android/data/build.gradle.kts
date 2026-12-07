plugins {
    alias(libs.plugins.tgk.android.library)
    alias(libs.plugins.tgk.android.hilt)
    alias(libs.plugins.room)
}

android {
    namespace = "com.tgk.studio.data"
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(projects.core)
    implementation(projects.coreNetwork)
    implementation(projects.coreSecurity)
    implementation(projects.domain)
    implementation(projects.integrationsYoutube)
    implementation(projects.integrationsFacebook)
    implementation(projects.integrationsRtmp)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.bundles.testing.unit)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.robolectric)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.truth)
}
