/*
 * Copyright 2020-2022 JetBrains s.r.o. and respective authors and developers.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE.txt file.
 */

package org.jetbrains.compose.test.utils

import org.jetbrains.compose.internal.Version
import org.junit.jupiter.api.Assumptions
import java.io.File

object TestProperties {
    val kotlinVersion: String
        get() = notNullSystemProperty("compose.tests.kotlin.version")

    val composeGradlePluginVersion: String
        get() = notNullSystemProperty("compose.tests.compose.gradle.plugin.version")

    val composeVersion: String
        get() = notNullSystemProperty("compose.tests.compose.version")

    // What JetBrains published the same Compose as, for the libraries this fork does not
    // publish (components, Compose HTML).
    val composeUpstreamVersion: String
        get() = notNullSystemProperty("compose.tests.compose.upstream.version")

    val composeMaterial3Version: String
        get() = notNullSystemProperty("compose.tests.compose.material3.version")

    val gradleVersion: String
        get() = notNullSystemProperty("compose.tests.gradle.version")

    val agpVersion: String
        get() = notNullSystemProperty("compose.tests.agp.version")

    val gradleConfigurationCache: Boolean
        get() = System.getProperty("compose.tests.gradle.configuration.cache") == "true"

    val summaryFile: File?
        get() = System.getProperty("compose.tests.summary.file")?.let { File(it) }

    val testJdksRoot: File?
        get() = System.getProperty("compose.tests.gradle.test.jdks.root")?.let { File(it) }

    private fun notNullSystemProperty(property: String): String =
        System.getProperty(property) ?: error("The '$property' system property is not set")
}

/**
 * Skips a test that builds an Android target on an Android Gradle plugin older than 9.1.0. Compose
 * 1.13's Android artifacts (androidx.compose.*:1.13.0-rc01) say so in their AAR metadata: "requires
 * Android Gradle plugin 9.1.0 or higher". AGP 9.1 runs on Gradle 9.3.1 and later, so the Gradle 8.13
 * cell, paired with the last AGP 8, covers everything but Android.
 */
fun assumeAgpBuildsComposeAndroid() {
    Assumptions.assumeTrue(Version.fromString(TestProperties.agpVersion) >= Version.fromString("9.1.0"))
}
