/*
 * Copyright 2026 thisisthepy and respective authors and developers.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE.txt file.
 */

package org.jetbrains.compose.internal

import com.android.build.api.variant.AndroidComponentsExtension
import com.android.build.api.variant.KotlinMultiplatformAndroidComponentsExtension
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.jetbrains.compose.resources.AGP_KMP_LIB_ID
import org.jetbrains.compose.resources.onAgpApplied

/**
 * The oldest Android Gradle plugin that builds an Android target with the plugin's Compose (#78;
 * extended/README.md, "Gradle and the Android Gradle plugin"). Compose 1.13's Android artifacts
 * (androidx.compose.*:1.13.0-rc01) say so in their AAR metadata, and an older AGP stops at
 * `checkAarMetadata` with one line per artifact and no word about Compose.
 */
internal const val MIN_AGP_FOR_ANDROID = "9.1.0"

/** The Gradle that AGP [MIN_AGP_FOR_ANDROID] itself needs. */
internal const val MIN_GRADLE_FOR_ANDROID = "9.3.1"

/** Null when [agpVersion] builds an Android target, else the message the build stops with. */
internal fun unsupportedAndroidGradlePluginMessage(projectPath: String, agpVersion: String): String? {
    if (Version.fromString(agpVersion) >= Version.fromString(MIN_AGP_FOR_ANDROID)) return null
    return "The Compose Multiplatform Extended Gradle plugin builds an Android target with Android Gradle " +
        "plugin $MIN_AGP_FOR_ANDROID and later; project '$projectPath' uses Android Gradle plugin $agpVersion. " +
        "Compose 1.13's Android artifacts require it in their AAR metadata. Android Gradle plugin " +
        "$MIN_AGP_FOR_ANDROID needs Gradle $MIN_GRADLE_FOR_ANDROID or later. The desktop, iOS and web " +
        "targets of this project build as they are; to build Android, update the Android Gradle plugin and Gradle."
}

/**
 * Stops a build that runs an Android task of this project on an Android Gradle plugin older than
 * [MIN_AGP_FOR_ANDROID], with a message that names the range. The check is made when the tasks to
 * run are known and not when the Android plugin is applied: a project that also has a desktop, an
 * iOS or a web target still builds those on Gradle 8.13, where no AGP 9 runs.
 */
internal fun Project.requireSupportedAndroidGradlePluginForAndroidTasks() {
    onAgpApplied { pluginId ->
        @Suppress("UnstableApiUsage")
        val agpVersion = if (pluginId == AGP_KMP_LIB_ID) {
            extensions.findByType(KotlinMultiplatformAndroidComponentsExtension::class.java)?.pluginVersion?.version
        } else {
            extensions.findByType(AndroidComponentsExtension::class.java)?.pluginVersion?.version
        }
        val message = agpVersion?.let { unsupportedAndroidGradlePluginMessage(path, it) } ?: return@onAgpApplied
        val prefix = if (path == ":") ":" else "$path:"
        gradle.taskGraph.whenReady { graph ->
            val runsAndroidTask = graph.allTasks.any { task ->
                task.path.startsWith(prefix) && ':' !in task.path.removePrefix(prefix) &&
                    task.javaClass.name.startsWith("com.android.")
            }
            if (runsAndroidTask) throw GradleException(message)
        }
    }
}
