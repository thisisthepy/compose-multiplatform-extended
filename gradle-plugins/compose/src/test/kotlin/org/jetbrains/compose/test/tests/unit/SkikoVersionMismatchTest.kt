/*
 * Copyright 2026 thisisthepy and respective authors and developers.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE.txt file.
 */

package org.jetbrains.compose.test.tests.unit

import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.testfixtures.ProjectBuilder
import org.jetbrains.compose.incompatibleSkikoUsages
import org.jetbrains.compose.internal.forkSkikoAwtGroup
import org.jetbrains.compose.skikoPlatformVersions
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * A request for an old skiko beside the fork's Compose on a target other than the desktop, with
 * the skiko the fork's Compose names: JetBrains' root (until 1.13.0-rc01-ext.3), or its own, which
 * leads to JetBrains' platform modules (since 1.13.0-ext.1).
 */
class SkikoVersionMismatchTest {
    @TempDir
    lateinit var dir: File

    private val jetBrains = "org.jetbrains.skiko"

    private fun module(group: String, name: String, version: String, variant: String) {
        val at = dir.resolve("repo/${group.replace('.', '/')}/$name/$version").apply { mkdirs() }
        at.resolve("$name-$version.klib").writeText("$group:$name:$version")
        at.resolve("$name-$version.pom").writeText(
            """
            <project xmlns="http://maven.apache.org/POM/4.0.0">
              <!-- do_not_remove: published-with-gradle-metadata -->
              <modelVersion>4.0.0</modelVersion>
              <groupId>$group</groupId><artifactId>$name</artifactId><version>$version</version>
            </project>
            """.trimIndent()
        )
        at.resolve("$name-$version.module").writeText(
            """
            {"formatVersion": "1.1",
             "component": {"group": "$group", "module": "$name", "version": "$version"},
             "variants": [{"name": "wasmJs", "attributes": {"org.gradle.usage": "kotlin-api"}, $variant}]}
            """.trimIndent()
        )
    }

    private fun platform(version: String) = module(
        jetBrains, "skiko-wasm-js", version,
        """"files": [{"name": "skiko.klib", "url": "skiko-wasm-js-$version.klib"}]"""
    )

    private fun root(group: String, version: String, platformVersion: String) {
        val up = "../../".repeat(group.count { it == '.' } + 3)
        module(
            group, "skiko", version,
            """"available-at": {"url": "${up}org/jetbrains/skiko/skiko-wasm-js/$platformVersion/skiko-wasm-js-$platformVersion.module",
               "group": "$jetBrains", "module": "skiko-wasm-js", "version": "$platformVersion"}"""
        )
    }

    @BeforeEach
    fun repository() {
        for (version in listOf("0.8.4", "0.156.1")) {
            platform(version)
            root(jetBrains, version, version)
        }
        root(forkSkikoAwtGroup, "1.13.0-ext.1", "0.156.1")
    }

    private fun resolved(vararg modules: String): List<ResolvedDependencyResult> {
        val project = ProjectBuilder.builder().withProjectDir(dir.resolve("project").apply { mkdirs() }).build()
        project.repositories.maven { it.setUrl(dir.resolve("repo").toURI()) }
        val klibs = project.configurations.create("klibs") { it.isCanBeConsumed = false }
        modules.forEach { project.dependencies.add("klibs", it) }
        val edges = klibs.incoming.resolutionResult.allDependencies
        return edges.map { it as? ResolvedDependencyResult ?: error("not resolved: $it") }
    }

    private fun mismatches(vararg modules: String) =
        incompatibleSkikoUsages(resolved(*modules), forkSkikoVersion = null).map { it.requested.displayName }

    @Test
    fun anOldSkikoBesideTheForksRootIsReported() {
        val modules = arrayOf("$forkSkikoAwtGroup:skiko:1.13.0-ext.1", "$jetBrains:skiko:0.8.4")
        assertEquals(listOf("$jetBrains:skiko:0.8.4"), mismatches(*modules))
        // What the warning says ran in its place.
        assertEquals("0.156.1", skikoPlatformVersions(resolved(*modules))["0.8.4"])
    }

    @Test
    fun anOldSkikoBesideJetBrainsRootIsReported() {
        assertEquals(
            listOf("$jetBrains:skiko:0.8.4"),
            mismatches("$jetBrains:skiko:0.156.1", "$jetBrains:skiko:0.8.4")
        )
    }

    @Test
    fun theSameSkikoIsNotReported() {
        assertEquals(emptyList<String>(), mismatches("$forkSkikoAwtGroup:skiko:1.13.0-ext.1", "$jetBrains:skiko:0.156.1"))
        assertEquals(emptyList<String>(), mismatches("$forkSkikoAwtGroup:skiko:1.13.0-ext.1"))
    }
}
