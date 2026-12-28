package org.jetbrains.compose

import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.artifacts.ModuleVersionIdentifier
import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.artifacts.component.ComponentSelector
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentSelector
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentSelector
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import org.jetbrains.compose.desktop.preview.internal.skikoVersionOf
import org.jetbrains.compose.internal.KOTLIN_JVM_PLUGIN_ID
import org.jetbrains.compose.internal.KOTLIN_MPP_PLUGIN_ID
import org.jetbrains.compose.internal.forkSkikoAwtGroup
import org.jetbrains.compose.internal.kotlinJvmExt
import org.jetbrains.compose.internal.mppExt
import org.jetbrains.compose.internal.utils.dependsOn
import org.jetbrains.compose.internal.utils.joinLowerCamelCase
import org.jetbrains.compose.internal.utils.provider
import org.jetbrains.compose.internal.utils.registerOrConfigure
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.KotlinTarget
import org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget

internal fun Project.configureRuntimeLibrariesCompatibilityCheck(extension: DependencyCompatibilityExtension) {
    plugins.withId(KOTLIN_MPP_PLUGIN_ID) {
        mppExt.targets.configureEach { target -> target.configureRuntimeLibrariesCompatibilityCheck(extension) }
    }
    plugins.withId(KOTLIN_JVM_PLUGIN_ID) {
        kotlinJvmExt.target.configureRuntimeLibrariesCompatibilityCheck(extension)
    }
}

private fun KotlinTarget.configureRuntimeLibrariesCompatibilityCheck(extension: DependencyCompatibilityExtension) {
    val target = this
    if (
        target.platformType == KotlinPlatformType.common ||
        target.platformType == KotlinPlatformType.androidJvm ||
        (target.platformType == KotlinPlatformType.jvm && target !is KotlinJvmTarget) //new AGP
    ) {
        return
    }
    compilations.configureEach { compilation ->
        val runtimeDependencyConfigurationName = if (target.platformType != KotlinPlatformType.native) {
            compilation.runtimeDependencyConfigurationName
        } else {
            compilation.compileDependencyConfigurationName
        } ?: return@configureEach
        val config = project.configurations.getByName(runtimeDependencyConfigurationName)

        val task = project.tasks.registerOrConfigure<RuntimeLibrariesCompatibilityCheck>(
            joinLowerCamelCase("check", target.name, compilation.name, "composeLibrariesCompatibility"),
        ) {
            expectedVersion.set(composeVersion)
            checkEnabled.set(extension.enabled)
            excludedModules.set(extension.excludedModules)
            projectPath.set(project.path)
            configurationName.set(runtimeDependencyConfigurationName)
            allDependencies.set(
                provider {
                    config.incoming.resolutionResult.allDependencies
                        .filterIsInstance<ResolvedDependencyResult>()
                }
            )            // Only on a JVM class path is there a skiko-awt jar; elsewhere this is empty.
            if (target.platformType == KotlinPlatformType.jvm) {
                forkSkikoAwtJars.from(
                    config.incoming.artifactView { view ->
                        view.componentFilter { id -> id is ModuleComponentIdentifier && id.group == forkSkikoAwtGroup }
                    }.files
                )
            }
        }
        compilation.compileTaskProvider.dependsOn(task)
    }
}

@DisableCachingByDefault(because = "Not worth caching")
internal abstract class RuntimeLibrariesCompatibilityCheck : DefaultTask() {
    private companion object {
        // The fork's libraries, which the plugin's version is expected of.
        val composeLibrariesForCheck = setOf(
            "${ComposeBuildConfig.composeLibrariesGroup}.foundation:foundation",
            "${ComposeBuildConfig.composeLibrariesGroup}.ui:ui"
        )

        // JetBrains' builds of the same libraries. They hold the same classes as the fork's,
        // under a group Gradle cannot match to the fork's, so any version of them next to the
        // fork's is a second copy rather than a version to align.
        val jetBrainsLibrariesForCheck = mapOf(
            "org.jetbrains.compose.foundation:foundation" to "${ComposeBuildConfig.composeLibrariesGroup}.foundation:foundation",
            "org.jetbrains.compose.ui:ui" to "${ComposeBuildConfig.composeLibrariesGroup}.ui:ui",
        )
    }

    @get:Input
    abstract val expectedVersion: Property<String>

    @get:Input
    abstract val projectPath: Property<String>

    @get:Input
    abstract val configurationName: Property<String>

    @get:Input
    abstract val allDependencies: SetProperty<ResolvedDependencyResult>

    @get:Input
    abstract val excludedModules: SetProperty<String>

    /** This fork's skiko-awt jars on the class path, which say what skiko they are (skikoVersionOf). */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val forkSkikoAwtJars: ConfigurableFileCollection

    @get:Internal
    abstract val checkEnabled: Property<Boolean>

    init {
        onlyIf {
            checkEnabled.get()
        }
    }

    @TaskAction
    fun run() {
        val expectedRuntimeVersion = expectedVersion.get()
        val excludes = excludedModules.get()
        val dependencies = allDependencies.get().filterNot { it.isExcludedBy(excludes) }
        val composeLibraries = dependencies
            .mapNotNull { it.selected.moduleVersion }
            .filter { lib ->
                val module = "${lib.group}:${lib.name}"
                module in composeLibrariesForCheck || module in jetBrainsLibrariesForCheck
            }
            .distinctBy { lib -> "${lib.group}:${lib.name}:${lib.version}" }
        val composeInconsistentVersions = composeLibraries.filter { lib ->
            "${lib.group}:${lib.name}" in jetBrainsLibrariesForCheck || lib.version != expectedRuntimeVersion
        }
        if (composeInconsistentVersions.isNotEmpty()) {
            logger.warn(
                getComposeMessage(
                    projectPath.get(),
                    configurationName.get(),
                    composeInconsistentVersions,
                    expectedRuntimeVersion
                )
            )
        }

        val forkSkikoVersion = forkSkikoAwtJars.files.firstNotNullOfOrNull { skikoVersionOf(it) }
        val skikoIncompatibleDependencyUsages = incompatibleSkikoUsages(dependencies, forkSkikoVersion)
        if (skikoIncompatibleDependencyUsages.isNotEmpty()) {
            logger.warn(
                getSkikoMessage(
                    projectPath.get(),
                    configurationName.get(),
                    skikoIncompatibleDependencyUsages,
                    skikoPlatformVersions(dependencies),
                    forkSkikoVersion,
                )
            )
        }
    }

    /**
     * Whether any module of this dependency edge - the dependent, the requested or the resolved one - is excluded
     * from the check. Project dependencies are never excluded: exclusions match only external modules.
     */
    private fun ResolvedDependencyResult.isExcludedBy(excludes: Set<String>): Boolean {
        if (excludes.isEmpty()) return false
        val modules = listOfNotNull(
            (from.id as? ModuleComponentIdentifier)?.let { it.group to it.module },
            (requested as? ModuleComponentSelector)?.let { it.group to it.module },
            (selected.id as? ModuleComponentIdentifier)?.let { it.group to it.module },
        )
        return modules.any { (group, name) -> group in excludes || "$group:$name" in excludes }
    }

    private fun getComposeMessage(
        projectName: String,
        configurationName: String,
        composeInconsistentVersions: List<ModuleVersionIdentifier>,
        expectedVersion: String,
    ): String = buildString {
        appendLine("w: Compose Multiplatform runtime dependencies' versions don't match with plugin version.")
        composeInconsistentVersions.forEach { library ->
            val expectedModule = jetBrainsLibrariesForCheck["${library.group}:${library.name}"]
                ?: "${library.group}:${library.name}"
            appendLine("    expected: '$expectedModule:$expectedVersion'")
            appendLine("    actual:   '${library.group}:${library.name}:${library.version}'")
            appendLine()
        }
        appendNoteAboutDependencyMismatch(projectName, configurationName)
        appendLine()
        appendLine("Please update Compose Multiplatform Gradle plugin's version or align dependencies' versions to match the current plugin version.")
    }

    private fun getSkikoMessage(
        projectName: String,
        configurationName: String,
        dependencyUsages: List<ResolvedDependencyResult>,
        platformVersions: Map<String, String>,
        forkSkikoVersion: String?,
    ): String = buildString {
        appendLine("w: Skiko dependencies' versions are incompatible.")
        dependencyUsages.forEach { usage ->
            val from = usage.from.moduleVersion
            val requested = usage.requested
            val selected = usage.selected.moduleVersion
            appendLine("    ${from.toModuleString()}")
            val answeredBy = if (selected?.group == forkSkikoAwtGroup) {
                "${selected.group}:${selected.name}:${selected.version} (skiko ${forkSkikoVersion ?: "?"})"
            } else {
                selected?.let { platformVersions[it.version] ?: it.version }
            }
            appendLine("    \\--- ${requested.toModuleString()} -> $answeredBy")
            appendLine()
        }
        appendNoteAboutDependencyMismatch(projectName, configurationName)
        appendLine()
        appendLine("Note: Skiko is considered implementation detail in Compose Multiplatform and might be incompatible across versions.")
        appendLine("Please align Skiko dependencies to the same version. If possible, avoid direct Skiko references and use Compose APIs instead.")
    }

    private fun StringBuilder.appendNoteAboutDependencyMismatch(
        projectName: String,
        configurationName: String,
    ) {
        appendLine("This may lead to compilation errors or unexpected behavior at runtime.")
        appendLine("Such version mismatch might be caused by dependency constraints in one of the included libraries.")
        val taskName = if (projectName.isNotEmpty() && !projectName.endsWith(":")) "$projectName:dependencies" else "${projectName}dependencies"
        appendLine("You can inspect resulted dependencies tree via `./gradlew $taskName  --configuration ${configurationName}`.")
        appendLine("See more details in Gradle documentation: https://docs.gradle.org/current/userguide/viewing_debugging_dependencies.html#sec:listing-dependencies")
        appendLine("If the mismatch is expected, you can exclude a library from this check:")
        appendLine("    compose { dependencyCompatibility { exclude(\"<group>\") } }")
    }

    private fun ModuleVersionIdentifier?.toModuleString() = when (this) {
        null -> "<unknown>"
        else -> "$group:$name:$version"
    }
    private fun ComponentSelector?.toModuleString(): String = when (this) {
        is ProjectComponentSelector -> "project $projectPath"
        is ModuleComponentSelector -> "$group:$module:$version"
        null -> "<unknown>"
        else -> displayName
    }
}

private const val SKIKO_GROUP = "org.jetbrains.skiko"
private const val SKIKO_ROOT = "skiko"
private val skikoModulesForFork = setOf(SKIKO_ROOT, "skiko-awt")

private val majorMinorRegex = """^(\d+)\.(\d+)""".toRegex()
private fun majorMinorVersion(version: String): String {
    val match = majorMinorRegex.find(version) ?: return version
    return "${match.groupValues[1]}.${match.groupValues[2]}"
}

/**
 * The version of the platform module (`skiko-wasm-js` and the like) that each resolved version of
 * JetBrains' skiko root leads to.
 *
 * The two differ since 1.13.0-ext.1: the fork's Compose names the fork's own root,
 * `org.thisisthepy.compose.skiko:skiko`, which sends every target but the desktop to JetBrains'
 * platform module. A library that names JetBrains' root keeps that root at the version it asked
 * for, and only the platform modules of the two roots meet and are resolved to one version.
 */
internal fun skikoPlatformVersions(dependencies: Collection<ResolvedDependencyResult>): Map<String, String> =
    dependencies.mapNotNull { dependency ->
        val root = dependency.from.moduleVersion ?: return@mapNotNull null
        val platform = dependency.selected.moduleVersion ?: return@mapNotNull null
        val leadsToPlatform = root.group == SKIKO_GROUP && root.name == SKIKO_ROOT &&
            platform.group == SKIKO_GROUP && platform.name.startsWith("$SKIKO_ROOT-")
        if (leadsToPlatform) root.version to platform.version else null
    }.toMap()

/** The requests for skiko that got another minor version of it than they asked for. */
internal fun incompatibleSkikoUsages(
    dependencies: Collection<ResolvedDependencyResult>,
    forkSkikoVersion: String?,
): List<ResolvedDependencyResult> {
    val platformVersions = skikoPlatformVersions(dependencies)
    return dependencies.filter { dependency ->
        val requested = dependency.requested as? ModuleComponentSelector ?: return@filter false
        val selected = dependency.selected.moduleVersion ?: return@filter false
        if (requested.version.isBlank() || requested.group != SKIKO_GROUP) return@filter false
        val runs = when {
            requested.module == SKIKO_ROOT && selected.group == SKIKO_GROUP && selected.name == SKIKO_ROOT ->
                platformVersions[selected.version] ?: selected.version
            // A request for skiko that this fork's skiko-awt answered (keepOneSkikoAwt): what
            // runs is skiko at the version the fork's skiko-awt was built from, whatever the
            // request said, so that is the version to compare (#78).
            requested.module in skikoModulesForFork && selected.group == forkSkikoAwtGroup ->
                forkSkikoVersion ?: return@filter false
            else -> return@filter false
        }
        majorMinorVersion(requested.version) != majorMinorVersion(runs)
    }
}
