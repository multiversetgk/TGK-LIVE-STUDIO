package com.tgk.studio.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies

class AndroidFeatureConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            with(pluginManager) {
                apply("tgk.android.library")
                apply("tgk.android.compose")
                apply("tgk.android.hilt")
            }

            dependencies {
                add("implementation", project(":core"))
                add("implementation", project(":core-ui"))
                add("implementation", project(":domain"))
                add("implementation", libs.findLibrary("androidx-lifecycle-runtime-compose").get())
                add("implementation", libs.findLibrary("androidx-lifecycle-viewmodel-compose").get())
                add("implementation", libs.findLibrary("androidx-navigation-compose").get())
                add("implementation", libs.findLibrary("androidx-hilt-navigation-compose").get())
                add("implementation", libs.findLibrary("kotlinx-collections-immutable").get())
                add("testImplementation", libs.findBundle("testing-unit").get())
            }
        }
    }
}
