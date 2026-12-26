/*
 * Copyright 2026 thisisthepy and respective authors and developers.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE.txt file.
 */

// components-resources built against the fork's Compose and published as
// org.thisisthepy.compose.components:components-resources. This file is the build file of
// upstream's components/resources/library (settings.gradle.kts points the project here), so the
// sources, the Android manifest and consumer-rules.pro are read from where upstream keeps them.
// The targets and the source set tree below repeat upstream's build.gradle.kts of that folder
// and have to follow it when it changes.

import java.util.Properties
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

plugins {
    kotlin("multiplatform")
    id("org.jetbrains.kotlin.plugin.compose")
    id("maven-publish")
    id("com.android.kotlin.multiplatform.library")
}

// The fork's Compose version, which is also the version this is published at: the plugin asks
// for the two together. gradle-plugins/gradle.properties holds the default.
val composeVersion: String = providers.gradleProperty("compose.version").orNull
    ?: Properties().apply {
        rootDir.resolve("../../gradle-plugins/gradle.properties").inputStream().use { load(it) }
    }.getProperty("compose.version")
val forkGroup = "org.thisisthepy.compose"

// Targets left out, comma separated: for a Compose that has no such variant, as
// 1.13.0-rc01-ext.2 on Maven Central has none for JS and a desktop-only build of the core fork
// has none for iOS or the web. The module is then published without them. The desktop and
// Android are always built.
val optionalTargets = listOf("js", "wasmJs", "iosArm64", "iosSimulatorArm64", "macosArm64")
val without: List<String> = providers.gradleProperty("components.without").orNull
    ?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
require(optionalTargets.containsAll(without)) { "components.without takes $optionalTargets, not $without" }

// The skiko the Compose in use is built with, read from Compose itself: what its macosArm64
// ui-graphics asks for. Nothing in this repository names a skiko version. From 1.13.0-ext.1 on that
// is the fork's own root, before it JetBrains'.
val skikoOfCompose = provider {
    val probe = configurations.detachedConfiguration(
        dependencies.create("$forkGroup.ui:ui-graphics:$composeVersion")
    ).apply {
        attributes {
            attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage::class.java, "kotlin-api"))
            attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category::class.java, Category.LIBRARY))
            attribute(KotlinPlatformType.attribute, KotlinPlatformType.native)
            attribute(KotlinNativeTarget.konanTargetAttribute, "macos_arm64")
        }
    }
    val skiko = probe.incoming.resolutionResult.allComponents
        .mapNotNull { it.moduleVersion }
        .firstOrNull { it.name == "skiko" && it.group in setOf("$forkGroup.skiko", "org.jetbrains.skiko") }
        ?: error("Compose $composeVersion's ui-graphics for macosArm64 names no $forkGroup.skiko:skiko and no org.jetbrains.skiko:skiko")
    "${skiko.group}:skiko:${skiko.version}"
}

// Part of the klib's unique name (see settings.gradle.kts). The published group is set below.
group = "components.resources"
version = composeVersion

// Nothing is written into upstream's folder.
layout.buildDirectory.set(rootDir.resolve("build/resources"))

kotlin {
    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }
    android {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
        namespace = "org.jetbrains.compose.components.resources"
        compileSdk = 37
        minSdk = 23

        androidResources.enable = true

        optimization {
            consumerKeepRules.apply {
                publish = true
                file("consumer-rules.pro")
            }
        }
    }
    if ("iosArm64" !in without) iosArm64()
    if ("iosSimulatorArm64" !in without) iosSimulatorArm64()
    if ("js" !in without) {
        js {
            browser()
        }
    }
    if ("wasmJs" !in without) {
        @OptIn(ExperimentalWasmDsl::class)
        wasmJs {
            browser()
        }
    }
    if ("macosArm64" !in without) macosArm64()

    applyDefaultHierarchyTemplate()
    sourceSets {
        all {
            languageSettings {
                optIn("kotlin.RequiresOptIn")
                optIn("kotlinx.cinterop.ExperimentalForeignApi")
                optIn("kotlin.experimental.ExperimentalNativeApi")
                optIn("org.jetbrains.compose.resources.InternalResourceApi")
                optIn("org.jetbrains.compose.resources.ExperimentalResourceApi")
            }
        }

        //          common
        //       ┌────┴────┐
        //    skiko       blocking
        //      │      ┌─────┴────────┐
        //  ┌───┴───┬──│────────┐     │
        //  │      native       │ jvmAndAndroid
        //  │    ┌───┴───┐      │   ┌───┴───┐
        // web   ios    macos   desktop    android

        val commonMain by getting {
            dependencies {
                implementation("$forkGroup.runtime:runtime:$composeVersion")
                implementation("$forkGroup.foundation:foundation:$composeVersion")
                implementation(libs.kotlinx.coroutines.core)
            }
        }
        val blockingMain by creating {
            dependsOn(commonMain)
        }
        val skikoMain by creating {
            dependsOn(commonMain)
        }
        val jvmAndAndroidMain by creating {
            dependsOn(blockingMain)
        }
        val desktopMain by getting {
            dependsOn(skikoMain)
            dependsOn(jvmAndAndroidMain)
        }
        val androidMain by getting {
            dependsOn(jvmAndAndroidMain)
            dependencies {
                // Only called in Android instrumented tests, where the library is there.
                compileOnly(libs.androidx.test.monitor)
            }
        }
        // Absent when every native target, or both web targets, are left out.
        findByName("nativeMain")?.apply {
            dependsOn(skikoMain)
            dependsOn(blockingMain)
        }
        findByName("webMain")?.apply {
            dependsOn(skikoMain)
            dependencies {
                implementation(libs.kotlinx.browser)
            }
        }
    }
}

// skikoMain uses org.jetbrains.skia directly. With JetBrains' Compose it comes with ui-graphics on
// every target, and with the fork's from 1.13.0-ext.1 on, whose org.thisisthepy.compose.skiko:skiko
// has all of them. Before that the fork's ui-graphics brought org.jetbrains.skiko:skiko on the klib
// targets and its own skiko-awt on the desktop, so no one module was common to the targets of
// skikoMain and its metadata compilation found no skia. Naming skiko here gives it one. On a
// desktop classpath the plugin keeps one skiko-awt, the fork's (skikoAwtOneCopy.kt).
dependencies.addProvider(kotlin.sourceSets.getByName("skikoMain").implementationConfigurationName, skikoOfCompose)

publishing {
    publications.withType<MavenPublication>().all {
        val target = name
        // After evaluation: the Kotlin plugin sets the artifact IDs itself before that
        // (https://youtrack.jetbrains.com/issue/KT-53520).
        afterEvaluate {
            groupId = "$forkGroup.components"
            artifactId = when (target) {
                "kotlinMultiplatform" -> "components-resources"
                "androidRelease" -> "components-resources-android"
                else -> "components-resources-$target"
            }
        }
        pom {
            name.set("Resources for Compose (thisisthepy)")
            description.set("JetBrains' components-resources, built against thisisthepy/compose-multiplatform-core-extended")
            url.set("https://github.com/thisisthepy/compose-multiplatform-extended")
            licenses {
                license {
                    name.set("The Apache License, Version 2.0")
                    url.set("http://www.apache.org/licenses/LICENSE-2.0.txt")
                }
            }
        }
    }
}
