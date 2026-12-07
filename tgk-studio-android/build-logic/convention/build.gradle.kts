import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    `kotlin-dsl`
}

group = "com.tgk.studio.buildlogic"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
    compileOnly(libs.compose.gradlePlugin)
    compileOnly(libs.ksp.gradlePlugin)
    compileOnly(libs.room.gradlePlugin)
}

gradlePlugin {
    plugins {
        register("androidApplication") {
            id = "tgk.android.application"
            implementationClass = "com.tgk.studio.buildlogic.AndroidApplicationConventionPlugin"
        }
        register("androidLibrary") {
            id = "tgk.android.library"
            implementationClass = "com.tgk.studio.buildlogic.AndroidLibraryConventionPlugin"
        }
        register("androidCompose") {
            id = "tgk.android.compose"
            implementationClass = "com.tgk.studio.buildlogic.AndroidComposeConventionPlugin"
        }
        register("androidHilt") {
            id = "tgk.android.hilt"
            implementationClass = "com.tgk.studio.buildlogic.AndroidHiltConventionPlugin"
        }
        register("androidFeature") {
            id = "tgk.android.feature"
            implementationClass = "com.tgk.studio.buildlogic.AndroidFeatureConventionPlugin"
        }
        register("jvmLibrary") {
            id = "tgk.jvm.library"
            implementationClass = "com.tgk.studio.buildlogic.JvmLibraryConventionPlugin"
        }
    }
}
