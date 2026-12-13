/*
 * Copyright 2026 thisisthepy and respective authors and developers.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE.txt file.
 */

// The fork's build of JetBrains' components-resources. The sources are upstream's, where upstream
// keeps them (components/resources/library); only this build is the fork's. See README.md.

pluginManagement {
    val upstream = java.util.Properties().apply {
        rootDir.resolve("../../components/gradle.properties").inputStream().use { load(it) }
    }
    repositories {
        google()
        gradlePluginPortal()
        mavenCentral()
    }
    plugins {
        kotlin("multiplatform").version(upstream.getProperty("kotlin.version"))
        id("org.jetbrains.kotlin.plugin.compose").version(upstream.getProperty("kotlin.version"))
        id("com.android.kotlin.multiplatform.library").version(upstream.getProperty("agp.version"))
    }
}

dependencyResolutionManagement {
    repositories {
        // First: a local build of the fork's Compose is found before a published one.
        mavenLocal()
        google()
        mavenCentral()
    }
    versionCatalogs {
        // Upstream's own catalog: coroutines, kotlinx-browser and the rest stay what upstream builds with.
        create("libs") {
            from(files("../../components/gradle/libs.versions.toml"))
        }
    }
}

// The root name and the project path are upstream's (components, :resources:library), because the
// klib's unique name is made of them: components.resources:library, as in JetBrains' artifact.
rootProject.name = "components"
include(":resources:library")
project(":resources").projectDir = rootDir.resolve("../../components/resources")
project(":resources:library").apply {
    projectDir = rootDir.resolve("../../components/resources/library")
    buildFileName = rootDir.resolve("resources.gradle.kts").relativeTo(projectDir).path
}
