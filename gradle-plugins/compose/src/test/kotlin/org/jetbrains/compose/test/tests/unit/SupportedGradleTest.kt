/*
 * Copyright 2026 thisisthepy and respective authors and developers.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE.txt file.
 */

package org.jetbrains.compose.test.tests.unit

import org.gradle.api.GradleException
import org.gradle.util.GradleVersion
import org.jetbrains.compose.internal.requireSupportedGradle
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/** The plugin runs on Gradle 8.13 and later, and says so below it (#78). */
class SupportedGradleTest {
    @Test
    fun theRangeStartsAt813() {
        for (version in listOf("8.13", "8.13-rc-1", "8.13.1", "8.14-rc-1", "9.3.1", "9.5.0", "10.0-milestone-1")) {
            requireSupportedGradle(GradleVersion.version(version))
        }
    }

    @Test
    fun belowTheRangeTheMessageNamesIt() {
        for (version in listOf("8.12.1", "8.12-rc-2", "7.6.4")) {
            val failure = assertThrows(GradleException::class.java) {
                requireSupportedGradle(GradleVersion.version(version))
            }
            assertEquals(
                "The Compose Multiplatform Extended Gradle plugin supports Gradle 8.13 and later; " +
                    "this build runs on Gradle $version. Update the Gradle wrapper " +
                    "(gradle wrapper --gradle-version 8.13, or a later version).",
                failure.message
            )
        }
    }
}
