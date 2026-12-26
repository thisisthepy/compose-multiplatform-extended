/*
 * Copyright 2026 thisisthepy and respective authors and developers.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE.txt file.
 */

package org.jetbrains.compose.internal

import org.gradle.api.Project
import org.gradle.api.artifacts.transform.CacheableTransform
import org.gradle.api.artifacts.transform.InputArtifact
import org.gradle.api.artifacts.transform.TransformAction
import org.gradle.api.artifacts.transform.TransformOutputs
import org.gradle.api.artifacts.transform.TransformParameters
import org.gradle.api.attributes.Attribute
import org.gradle.api.file.FileSystemLocation
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

private const val KLIB = "klib"
private const val NAMES_AS_BUILT = "as-built"
private const val NAMES_FORK = "fork"

// Whose Compose a klib's manifest names. Only this plugin sets it, on klibs and on what resolves them.
private val composeNames = Attribute.of("org.thisisthepy.compose.klib.names", String::class.java)

// "org.jetbrains.compose.<subgroup>:<module>", the colon escaped as java.util.Properties writes it.
private val jetBrainsName = Regex("""org\.jetbrains\.compose\.([\w.-]+)(\\?:)([\w-]+)""")

/**
 * A Kotlin/Native klib's [manifest] with the modules it depends on named as the fork names them
 * ([forkGroup]), or null when there is nothing to change: another platform's klib, or one that
 * names none of the modules the fork publishes at [forkVersion].
 *
 * Only `depends` changes. `unique_name` is the library's own, which the compiler compares with its
 * coordinates.
 */
internal fun withForkNames(manifest: String, forkGroup: String, forkVersion: String): String? {
    val lines = manifest.split("\n")
    if (lines.none { it.startsWith("native_targets=") }) return null
    var changed = false
    val result = lines.joinToString("\n") { line ->
        if (!line.startsWith("depends=")) return@joinToString line
        jetBrainsName.replace(line) { name ->
            val (subgroup, colon, module) = name.destructured
            // The fork's components keep the name JetBrains' have (replacedOnKlibPlatforms).
            if (replacedOnKlibPlatforms(subgroup) || !forkPublishes(subgroup, module, forkVersion)) return@replace name.value
            changed = true
            "$forkGroup.$subgroup$colon$module"
        }
    }
    return result.takeIf { changed }
}

/** Copies [klib] to [output] with its manifests renamed; false, and no file, when nothing changes. */
internal fun renameComposeInKlib(klib: File, output: () -> File, forkGroup: String, forkVersion: String): Boolean {
    ZipFile(klib).use { zip ->
        val renamed = zip.entries().asSequence()
            .filter { !it.isDirectory && (it.name == "manifest" || it.name.endsWith("/manifest")) }
            .mapNotNull { entry ->
                val manifest = zip.getInputStream(entry).use { it.readBytes() }.toString(Charsets.UTF_8)
                withForkNames(manifest, forkGroup, forkVersion)?.let { entry.name to it.toByteArray(Charsets.UTF_8) }
            }.toMap()
        if (renamed.isEmpty()) return false
        ZipOutputStream(output().outputStream().buffered()).use { out ->
            for (entry in zip.entries()) {
                out.putNextEntry(ZipEntry(entry.name).also { it.time = entry.time })
                val bytes = renamed[entry.name]
                if (bytes != null) out.write(bytes) else zip.getInputStream(entry).use { it.copyTo(out) }
                out.closeEntry()
            }
        }
    }
    return true
}

@CacheableTransform
internal abstract class ComposeNamesInKlib : TransformAction<ComposeNamesInKlib.Parameters> {
    interface Parameters : TransformParameters {
        @get:Input
        val forkGroup: Property<String>

        @get:Input
        val forkVersion: Property<String>
    }

    @get:InputArtifact
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val klib: Provider<FileSystemLocation>

    override fun transform(outputs: TransformOutputs) {
        val input = klib.get().asFile
        val renamed = input.isFile && renameComposeInKlib(
            input, { outputs.file(input.name) }, parameters.forkGroup.get(), parameters.forkVersion.get(),
        )
        if (!renamed) if (input.isDirectory) outputs.dir(klib) else outputs.file(klib)
    }
}

/**
 * Libraries built against JetBrains' Compose klibs link on the fork's on Kotlin/Native
 * (compose-multiplatform-core-extended#431). A klib finds the modules it was compiled with by the
 * names in its manifest, `org.jetbrains.compose.ui:ui`, and the fork's are named
 * `org.thisisthepy.compose.ui:ui`. Every klib a Kotlin/Native configuration resolves therefore passes through
 * [ComposeNamesInKlib], which gives those names as the fork's and leaves the code untouched.
 */
internal fun Project.nameForkComposeInKlibs(forkGroup: String, forkVersion: String) {
    dependencies.artifactTypes.maybeCreate(KLIB).attributes.attribute(composeNames, NAMES_AS_BUILT)
    dependencies.registerTransform(ComposeNamesInKlib::class.java) {
        // Not by artifact type: libraries say "klib" or, the older ones, "org.jetbrains.kotlin.klib".
        it.from.attribute(composeNames, NAMES_AS_BUILT)
        it.to.attribute(composeNames, NAMES_FORK)
        it.parameters.forkGroup.set(forkGroup)
        it.parameters.forkVersion.set(forkVersion)
    }
    // After evaluation: the Kotlin plugin creates a configuration first and says afterwards that it
    // is not consumable. One that is consumable is left out, or the attribute would be published.
    afterEvaluate {
        configurations.configureEach {
            if (it.isCanBeResolved && !it.isCanBeConsumed &&
                it.attributes.getAttribute(kotlinPlatformType)?.toString() == "native"
            ) {
                it.attributes.attribute(composeNames, NAMES_FORK)
            }
        }
    }
}
