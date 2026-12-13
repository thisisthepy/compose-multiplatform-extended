/*
 * Copyright 2026 thisisthepy and respective authors and developers.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE.txt file.
 */

package org.jetbrains.compose.test.tests.unit

import org.gradle.testfixtures.ProjectBuilder
import org.jetbrains.compose.internal.forkSkikoAwtGroup
import org.jetbrains.compose.internal.keepOneSkikoAwt
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * One skiko-awt on a classpath, this fork's, whether or not the fork's module already declares
 * JetBrains' capability in its own metadata.
 */
class SkikoAwtOneCopyTest {
    @TempDir
    lateinit var dir: File

    /** A module with Gradle module metadata in a Maven repository under [dir]. */
    private fun module(group: String, version: String, capabilities: List<Triple<String, String, String>>) {
        val at = dir.resolve("repo/${group.replace('.', '/')}/skiko-awt/$version").apply { mkdirs() }
        at.resolve("skiko-awt-$version.jar").writeText(group)
        at.resolve("skiko-awt-$version.pom").writeText(
            """
            <project xmlns="http://maven.apache.org/POM/4.0.0">
              <!-- do_not_remove: published-with-gradle-metadata -->
              <modelVersion>4.0.0</modelVersion>
              <groupId>$group</groupId><artifactId>skiko-awt</artifactId><version>$version</version>
            </project>
            """.trimIndent()
        )
        val declared = if (capabilities.isEmpty()) "" else capabilities.joinToString(
            prefix = """, "capabilities": [""", postfix = "]"
        ) { (g, n, v) -> """{"group": "$g", "name": "$n", "version": "$v"}""" }
        at.resolve("skiko-awt-$version.module").writeText(
            """
            {"formatVersion": "1.1",
             "component": {"group": "$group", "module": "skiko-awt", "version": "$version"},
             "variants": [{"name": "runtimeElements",
               "attributes": {"org.gradle.usage": "java-runtime", "org.gradle.category": "library"},
               "files": [{"name": "skiko-awt-$version.jar", "url": "skiko-awt-$version.jar"}]$declared}]}
            """.trimIndent()
        )
    }

    private fun resolved(forkVersion: String): List<String> {
        val project = ProjectBuilder.builder().withProjectDir(dir.resolve("project").apply { mkdirs() }).build()
        project.repositories.maven { it.setUrl(dir.resolve("repo").toURI()) }
        project.keepOneSkikoAwt()
        val classpath = project.configurations.create("classpath") { it.isCanBeConsumed = false }
        project.dependencies.add("classpath", "org.jetbrains.skiko:skiko-awt:0.144.6")
        project.dependencies.add("classpath", "$forkSkikoAwtGroup:skiko-awt:$forkVersion")
        return classpath.resolve().map { it.readText() }
    }

    @Test
    fun theForksModuleReplacesJetBrains() {
        module("org.jetbrains.skiko", "0.144.6", emptyList())
        module(forkSkikoAwtGroup, "1.13.0-rc01-ext.2", emptyList())
        assertEquals(listOf(forkSkikoAwtGroup), resolved("1.13.0-rc01-ext.2"))
    }

    @Test
    fun aModuleThatAlreadyDeclaresTheCapabilityResolves() {
        // What the core fork published as skiko-awt 1.11.1-ext.1: its own capability and JetBrains',
        // the second at skiko's version. packageNativeImage of the AwtFree samples stopped on it (#88).
        module("org.jetbrains.skiko", "0.144.6", emptyList())
        module(
            forkSkikoAwtGroup, "1.11.1-ext.1",
            listOf(
                Triple(forkSkikoAwtGroup, "skiko-awt", "1.11.1-ext.1"),
                Triple("org.jetbrains.skiko", "skiko-awt", "0.144.6.1"),
            )
        )
        assertEquals(listOf(forkSkikoAwtGroup), resolved("1.11.1-ext.1"))
    }
}
