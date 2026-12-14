/*
 * Copyright 2026 thisisthepy and respective authors and developers.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE.txt file.
 */

package org.jetbrains.compose.test.tests.unit

import org.jetbrains.compose.internal.unsupportedAndroidGradlePluginMessage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** An Android target needs Android Gradle plugin 9.1.0 or later, and the plugin says so below it (#78). */
class SupportedAndroidGradlePluginTest {
    @Test
    fun theRangeStartsAt910() {
        for (version in listOf("9.1.0", "9.1.1", "9.2.0", "9.3.0-alpha02", "10.0.0")) {
            assertNull(unsupportedAndroidGradlePluginMessage(":app", version), version)
        }
    }

    @Test
    fun belowTheRangeTheMessageNamesItAndTheProject() {
        for (version in listOf("8.13.2", "9.0.1", "9.1.0-rc01")) {
            assertEquals(
                "The Compose Multiplatform Extended Gradle plugin builds an Android target with Android Gradle " +
                    "plugin 9.1.0 and later; project ':shared' uses Android Gradle plugin $version. " +
                    "Compose 1.13's Android artifacts require it in their AAR metadata. Android Gradle plugin " +
                    "9.1.0 needs Gradle 9.3.1 or later. The desktop, iOS and web " +
                    "targets of this project build as they are; to build Android, update the Android Gradle plugin and Gradle.",
                unsupportedAndroidGradlePluginMessage(":shared", version)
            )
        }
    }
}
