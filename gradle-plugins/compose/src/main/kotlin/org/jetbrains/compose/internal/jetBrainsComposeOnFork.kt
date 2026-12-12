/*
 * Copyright 2026 thisisthepy and respective authors and developers.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE.txt file.
 */

package org.jetbrains.compose.internal

import org.gradle.api.Project
import org.gradle.api.attributes.Attribute
import org.gradle.api.artifacts.component.ModuleComponentSelector
import org.jetbrains.compose.ComposeBuildConfig
import org.jetbrains.compose.composeMaterial3Version
import org.jetbrains.compose.composeVersion
import org.jetbrains.compose.desktop.application.internal.HOT_RELOAD_DEV_TOOLS_CONFIGURATION
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

/** `false` keeps JetBrains' Compose modules as they are asked for (see [useForkForJetBrainsCompose]). */
internal const val SUBSTITUTE_JETBRAINS_COMPOSE = "org.thisisthepy.compose.substituteJetBrainsCompose"

private const val JETBRAINS_COMPOSE_GROUP = "org.jetbrains.compose"

// The groups this fork publishes under org.thisisthepy.compose: only these are replaced. The
// rest of org.jetbrains.compose (components, Compose HTML, hot reload and whatever JetBrains adds)
// is JetBrains' alone.
private val forkPublishedSubgroups = setOf(
    "runtime", "ui", "foundation", "animation", "material", "material3", "desktop",
)

// The fork published these two only on its 1.11 line. From 1.13 its Compose names JetBrains'
// own (`org.jetbrains.compose.collection-internal:collection:1.10.0`, which androidx.collection
// also redirects to), so replacing them asks for a module that does not exist.
private val forkPublishedUntil113 = setOf("annotation-internal", "collection-internal")

private const val MATERIAL_ICONS_CORE = "material-icons-core"
private const val MATERIAL_ICONS_EXTENDED = "material-icons-extended"

private fun String.isModuleOrItsPlatformModule(root: String) = this == root || startsWith("$root-")

/** Whether [forkVersion] (`<upstream version>-ext.<N>`) is of the 1.11 line, the fork's first. */
internal fun isFork111Line(forkVersion: String): Boolean {
    val parts = forkVersion.split('.', '-')
    val major = parts.getOrNull(0)?.toIntOrNull() ?: return false
    val minor = parts.getOrNull(1)?.toIntOrNull() ?: return false
    return major == 1 && minor < 13
}

/**
 * Whether the fork publishes `org.thisisthepy.compose.<subgroup>:<module>` at [forkVersion], so
 * that JetBrains' module of the same name can be resolved as it.
 *
 * - annotation-internal and collection-internal: on the 1.11 line only.
 * - the Material icons: `material-icons-extended` never (JetBrains stopped at 1.7.3 and the fork
 *   does not build it); `material-icons-core` from 1.13. Their platform modules
 *   (`material-icons-extended-desktop` and the like) follow the root.
 */
internal fun forkPublishes(subgroup: String, module: String, forkVersion: String): Boolean {
    val line111 = isFork111Line(forkVersion)
    if (subgroup in forkPublishedUntil113) return line111
    if (subgroup !in forkPublishedSubgroups) return false
    if (subgroup == "material") {
        if (module.isModuleOrItsPlatformModule(MATERIAL_ICONS_EXTENDED)) return false
        if (module.isModuleOrItsPlatformModule(MATERIAL_ICONS_CORE)) return !line111
    }
    return true
}

// Read by name: the Kotlin plugin's attribute, whatever class loader its type comes from.
private val kotlinPlatformType = Attribute.of("org.jetbrains.kotlin.platform.type", KotlinPlatformType::class.java)

/**
 * Whether a configuration of this Kotlin platform (null when it names none, as a plain Java or a
 * detached configuration does) gets the fork's modules for JetBrains'.
 *
 * Only where the libraries are jars. A klib is linked against the modules it was compiled with
 * by their names, and the fork's klibs are named `org.thisisthepy.compose.*`: a library built
 * against JetBrains' klibs then fails at run time with an IrLinkageError ("No function found for
 * symbol") although the fork's klib has the function. So Kotlin/Native, Wasm, JS and the common
 * metadata keep what they ask for.
 */
internal fun replacesJetBrainsCompose(kotlinPlatform: String?): Boolean =
    kotlinPlatform == null || kotlinPlatform == "jvm" || kotlinPlatform == "androidJvm"

/**
 * Libraries built against JetBrains' Compose (JetBrains' lifecycle, navigation and most of the
 * ecosystem) name `org.jetbrains.compose.<x>:<y>`. This fork publishes the same modules as
 * `org.thisisthepy.compose.<x>:<y>`, which Gradle cannot match to JetBrains', so such a library
 * put a second Compose on the classpath next to the fork's, at an older version (#78).
 *
 * Every such request is resolved as the fork's module at the version this plugin's aliases use,
 * as `compose("org.jetbrains.compose.ui:ui")` already is. Only the groups the fork publishes are
 * replaced ([forkPublishes]); modules only JetBrains publishes are left alone, and so are the hot reload dev
 * tools, which run JetBrains' own Compose.
 * `org.thisisthepy.compose.substituteJetBrainsCompose=false` turns this off.
 *
 * The rule is also given to the other projects of the build. A project that depends on one using
 * this plugin resolves that project's dependencies again on its own classpath, where nothing would
 * replace them: an Android application module without this plugin received the fork's `ui-android`
 * from its library module and JetBrains' `ui-android` from that module's
 * `org.jetbrains.compose.components:components-resources`, and the manifest merger stopped on the
 * namespace the two share (ResourcesTest.testFinalArtefacts).
 */
internal fun Project.useForkForJetBrainsCompose() {
    if (providers.gradleProperty(SUBSTITUTE_JETBRAINS_COMPOSE).orNull?.trim()?.equals("false", ignoreCase = true) == true) return
    val version = composeVersion
    val material3Version = composeMaterial3Version
    for (each in rootProject.allprojects) each.replaceJetBrainsComposeOnce(version, material3Version)
}

private const val RULE_INSTALLED = "org.thisisthepy.compose.internal.jetBrainsComposeReplaced"

/** Once per project, whichever project's plugin gets there first: the versions are the build's. */
private fun Project.replaceJetBrainsComposeOnce(version: String, material3Version: String) {
    val extra = extensions.extraProperties
    if (extra.has(RULE_INSTALLED)) return
    extra.set(RULE_INSTALLED, true)
    val forkGroup = ComposeBuildConfig.composeLibrariesGroup
    configurations.configureEach { configuration ->
        if (configuration.name == HOT_RELOAD_DEV_TOOLS_CONFIGURATION) return@configureEach
        configuration.resolutionStrategy.dependencySubstitution.all { substitution ->
            if (!replacesJetBrainsCompose(configuration.attributes.getAttribute(kotlinPlatformType)?.toString())) return@all
            val requested = substitution.requested as? ModuleComponentSelector ?: return@all
            val group = requested.group
            if (!group.startsWith("$JETBRAINS_COMPOSE_GROUP.")) return@all
            val subgroup = group.removePrefix("$JETBRAINS_COMPOSE_GROUP.")
            if (!forkPublishes(subgroup, requested.module, version)) return@all
            val target = if (subgroup == "material3") material3Version else version
            substitution.useTarget(
                "$forkGroup.$subgroup:${requested.module}:$target",
                "this fork's Compose replaces JetBrains' ($SUBSTITUTE_JETBRAINS_COMPOSE=false keeps it)",
            )
        }
    }
}
