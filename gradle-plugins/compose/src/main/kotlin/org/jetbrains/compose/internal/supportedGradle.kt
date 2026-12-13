/*
 * Copyright 2026 thisisthepy and respective authors and developers.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE.txt file.
 */

package org.jetbrains.compose.internal

import org.gradle.api.GradleException
import org.gradle.util.GradleVersion

/** The oldest Gradle the plugin supports and is tested on (#78; extended/README.md, "Gradle and the Android Gradle plugin"). */
internal const val MIN_SUPPORTED_GRADLE = "8.13"

/**
 * Stops below the supported range with a message that names it, instead of whatever a missing
 * Gradle API would say later. A snapshot or release candidate counts as its base version.
 */
internal fun requireSupportedGradle(current: GradleVersion = GradleVersion.current()) {
    if (current.baseVersion < GradleVersion.version(MIN_SUPPORTED_GRADLE)) {
        throw GradleException(
            "The Compose Multiplatform Extended Gradle plugin supports Gradle $MIN_SUPPORTED_GRADLE and later; " +
                "this build runs on Gradle ${current.version}. Update the Gradle wrapper " +
                "(gradle wrapper --gradle-version $MIN_SUPPORTED_GRADLE, or a later version)."
        )
    }
}
