/*
 * Copyright 2026 thisisthepy and respective authors and developers.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE.txt file.
 */

package org.jetbrains.compose.test.tests.unit

import org.jetbrains.compose.internal.renameComposeInKlib
import org.jetbrains.compose.internal.withForkNames
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JetBrainsNamesInKlibsTest {
    private val group = "org.thisisthepy.compose"
    private val version = "1.13.0-ext.1"

    private fun manifest(depends: String, targets: String = "native_targets=macos_arm64\n") =
        "abi_version=2.4.0\n${targets}depends=$depends\nunique_name=org.jetbrains.compose.ui\\:own\n"

    private fun depends(names: String) = withForkNames(manifest(names), group, version)

    @Test
    fun theModulesTheForkPublishesTakeItsNames() {
        assertEquals(
            manifest("stdlib org.thisisthepy.compose.ui\\:ui org.thisisthepy.compose.ui\\:ui-uikit-cinterop-objcUtils org.thisisthepy.compose.material3\\:material3"),
            depends("stdlib org.jetbrains.compose.ui\\:ui org.jetbrains.compose.ui\\:ui-uikit-cinterop-objcUtils org.jetbrains.compose.material3\\:material3"),
        )
        assertEquals(manifest("org.thisisthepy.compose.ui:ui"), depends("org.jetbrains.compose.ui:ui"))
    }

    @Test
    fun whatTheForkDoesNotPublishKeepsItsName() {
        assertNull(depends("androidx.compose.runtime\\:runtime org.jetbrains.androidx.lifecycle\\:lifecycle-runtime-compose"))
        assertNull(depends("org.jetbrains.compose.material\\:material-icons-extended org.jetbrains.compose.collection-internal\\:collection"))
        assertNull(depends("org.jetbrains.compose.components\\:components-resources"))
        assertEquals(
            manifest("org.jetbrains.compose.material\\:material-icons-extended org.thisisthepy.compose.material\\:material-icons-core"),
            depends("org.jetbrains.compose.material\\:material-icons-extended org.jetbrains.compose.material\\:material-icons-core"),
        )
    }

    @Test
    fun otherPlatformsKlibsAreLeftAlone() {
        assertNull(withForkNames(manifest("org.jetbrains.compose.ui\\:ui", targets = ""), group, version))
    }

    @Test
    fun onlyTheManifestOfAKlibChanges(@TempDir dir: File) {
        val code = ByteArray(100_000) { (it * 31).toByte() }
        val klib = File(dir, "library.klib")
        ZipOutputStream(klib.outputStream()).use { zip ->
            for ((name, bytes) in listOf(
                "default/manifest" to manifest("org.jetbrains.compose.ui\\:ui").toByteArray(), "default/ir/bodies.knb" to code,
            )) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        val output = File(dir, "renamed.klib")
        assertTrue(renameComposeInKlib(klib, { output }, group, version))
        ZipFile(output).use { zip ->
            assertEquals(listOf("default/manifest", "default/ir/bodies.knb"), zip.entries().toList().map { it.name })
            assertContentEquals(code, zip.getInputStream(zip.getEntry("default/ir/bodies.knb")).readBytes())
            assertEquals(manifest("org.thisisthepy.compose.ui\\:ui"), zip.getInputStream(zip.getEntry("default/manifest")).reader().readText())
        }
        // Already the fork's: no second copy is made.
        assertFalse(renameComposeInKlib(output, { error("no output is asked for") }, group, version))
    }
}
