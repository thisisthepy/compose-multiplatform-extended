package org.jetbrains.compose.test.tests.integration

import org.jetbrains.compose.desktop.application.internal.ComposeProperties
import org.jetbrains.compose.internal.utils.OS
import org.jetbrains.compose.internal.utils.currentOS
import org.jetbrains.compose.test.utils.GradlePluginTestBase
import org.jetbrains.compose.test.utils.TestProject
import org.jetbrains.compose.test.utils.androidStopsBelowAgp910
import org.jetbrains.compose.test.utils.checks
import org.jetbrains.compose.test.utils.modify
import kotlin.test.Test

class RuntimeLibrariesCompatibilityCheckTest : GradlePluginTestBase() {

    @Test
    fun correctConfigurationDoesntPrintWarning(): Unit = with(
        testProject("misc/compatibilityLibCheck")
    ) {
        val logMsg = "w: Compose Multiplatform runtime dependencies' versions don't match with plugin version."
        // The project has an Android target, and the checks below run its tasks.
        if (androidStopsBelowAgp910("assembleAndroidMain")) return
        gradle("assembleAndroidMain").checks {
            check.logDoesntContain("checkAndroidMainComposeLibrariesCompatibility")
            check.logDoesntContain(logMsg)
        }
        gradle("metadataMainClasses").checks {
            check.logDoesntContain("checkMetadataMainComposeLibrariesCompatibility")
            check.logDoesntContain(logMsg)
        }
        gradle("jvmTestClasses").checks {
            check.taskSuccessful(":checkJvmMainComposeLibrariesCompatibility")
            check.taskSuccessful(":checkJvmTestComposeLibrariesCompatibility")
            check.logDoesntContain(logMsg)
        }
        checkMainTargetsCompatibility(logMsg, warningExpected = false)

        // The fork has published no other version to mismatch with, so the mismatch here is
        // the one that matters in practice: JetBrains' build of the same library next to the
        // plugin's, which is a second copy of the same classes whatever its version, when the
        // plugin is told to keep JetBrains' modules as they are asked for.
        file("build.gradle.kts").modify {
            it.replace(
                "api(\"org.thisisthepy.compose.ui:ui:${defaultTestEnvironment.composeVersion}\")",
                "api(\"org.jetbrains.compose.ui:ui:1.9.3\")"
            ).replace(
                "api(\"org.thisisthepy.compose.foundation:foundation:${defaultTestEnvironment.composeVersion}\")",
                "api(\"org.jetbrains.compose.foundation:foundation:1.9.3\")"
            )
        }
        val msg = buildString {
            appendLine("w: Compose Multiplatform runtime dependencies' versions don't match with plugin version.")
            appendLine("    expected: 'org.thisisthepy.compose.ui:ui:${defaultTestEnvironment.composeVersion}'")
            appendLine("    actual:   'org.jetbrains.compose.ui:ui:1.9.3'")
            appendLine("")
            appendLine("    expected: 'org.thisisthepy.compose.foundation:foundation:${defaultTestEnvironment.composeVersion}'")
            appendLine("    actual:   'org.jetbrains.compose.foundation:foundation:1.9.3'")
        }
        // The plugin resolves JetBrains' Compose as the fork's (useForkForJetBrainsCompose) where
        // the libraries are jars, so by default the JVM has no second copy to warn about. A klib
        // platform keeps JetBrains' build (a klib links by module name), and the check says so.
        checkMainTargetsCompatibility(msg, warningExpected = false, klibWarningExpected = true)
        // Kept as asked for, JetBrains' build is the second copy again, and the check says so.
        file("gradle.properties").appendText("\norg.thisisthepy.compose.substituteJetBrainsCompose=false\n")
        checkMainTargetsCompatibility(msg, warningExpected = true)
        checkMainTargetsCompatibility(msg, warningExpected = false, disabled = true)
    }

    @Test
    fun skikoIncompatibleWarning(): Unit = with(
        testProject("misc/compatibilityLibCheck")
    ) {
        val logMsg = "w: Skiko dependencies' versions are incompatible."
        gradle("metadataMainClasses").checks {
            check.logDoesntContain("checkMetadataMainComposeLibrariesCompatibility")
            check.logDoesntContain(logMsg)
        }
        checkMainTargetsCompatibility(logMsg, warningExpected = false)
        gradle("jvmTestClasses").checks {
            check.taskSuccessful(":checkJvmMainComposeLibrariesCompatibility")
            check.taskSuccessful(":checkJvmTestComposeLibrariesCompatibility")
            check.logDoesntContain(logMsg)
        }

        // In case of dependency to old compose:ui without skiko explicitly, no warning should be emitted.
        file("build.gradle.kts").modify {
            it.replace(
                "api(\"org.thisisthepy.compose.foundation:foundation:${defaultTestEnvironment.composeVersion}\")",
                "api(\"org.thisisthepy.compose.foundation:foundation:${defaultTestEnvironment.composeVersion}\")\n" +
                        "            implementation(\"$OLD_COMPOSE_DEPENDENCY\")",
            )
        }
        checkMainTargetsCompatibility(logMsg, warningExpected = false)

        // Direct explicit dependency on old skiko introduces requested-version mismatch versus selected version,
        // so warning should be emitted.
        file("build.gradle.kts").modify {
            it.replace(
                "implementation(\"$OLD_COMPOSE_DEPENDENCY\")",
                "implementation(\"$OLD_COMPOSE_DEPENDENCY\")\n" +
                        "            implementation(\"$OLD_SKIKO_DEPENDENCY\")",
            )
        }
        checkMainTargetsCompatibility(logMsg, warningExpected = true)
        checkMainTargetsCompatibility(logMsg, warningExpected = false, disabled = true)
    }

    @Test
    fun excludedLibrariesAreNotChecked(): Unit = with(
        testProject("misc/compatibilityLibCheck")
    ) {
        val logMsg = "w: Skiko dependencies' versions are incompatible."
        file("build.gradle.kts").modify {
            it.replace(
                "api(\"org.thisisthepy.compose.foundation:foundation:${defaultTestEnvironment.composeVersion}\")",
                "api(\"org.thisisthepy.compose.foundation:foundation:${defaultTestEnvironment.composeVersion}\")\n" +
                        "            implementation(\"$OLD_SKIKO_DEPENDENCY\")",
            )
        }
        checkJvmMainCompatibility(logMsg, warningExpected = true)

        configureCompatibilityCheck(excludes = arrayOf("org.example.unrelated", "org.jetbrains.skiko:other"))
        checkJvmMainCompatibility(logMsg, warningExpected = true)

        configureCompatibilityCheck(excludes = arrayOf("org.jetbrains.skiko:skiko"))
        checkJvmMainCompatibility(logMsg, warningExpected = false)

        configureCompatibilityCheck(excludes = arrayOf("org.jetbrains.skiko"))
        checkJvmMainCompatibility(logMsg, warningExpected = false)

        configureCompatibilityCheck(enabled = false)
        checkJvmMainCompatibility(logMsg, warningExpected = false, skipped = true)
    }

    @Test
    fun invalidExclusionNotationFailsTheBuild(): Unit = with(
        testProject("misc/compatibilityLibCheck")
    ) {
        configureCompatibilityCheck(excludes = arrayOf("org.jetbrains.skiko:skiko:0.8.4"))
        gradleFailure("jvmMainClasses").checks {
            check.logContains("Invalid library notation 'org.jetbrains.skiko:skiko:0.8.4'")
        }
    }

    private fun TestProject.configureCompatibilityCheck(
        enabled: Boolean? = null,
        excludes: Array<String> = emptyArray(),
    ) {
        val marker = "// compatibility check configuration"
        val configuration = buildString {
            appendLine(marker)
            appendLine("compose {")
            appendLine("    dependencyCompatibility {")
            if (enabled != null) appendLine("        enabled.set($enabled)")
            excludes.forEach { appendLine("        exclude(\"$it\")") }
            appendLine("    }")
            appendLine("}")
        }
        file("build.gradle.kts").modify { it.substringBefore(marker) + configuration }
    }

    private fun TestProject.checkJvmMainCompatibility(
        warningMessage: String,
        warningExpected: Boolean,
        skipped: Boolean = false,
    ) {
        gradle("jvmMainClasses").checks {
            if (skipped) {
                check.taskSkipped(":checkJvmMainComposeLibrariesCompatibility")
            } else {
                check.taskSuccessful(":checkJvmMainComposeLibrariesCompatibility")
            }
            if (warningExpected) check.logContains(warningMessage) else check.logDoesntContain(warningMessage)
        }
    }

    private fun TestProject.checkMainTargetsCompatibility(
        warningMessage: String,
        warningExpected: Boolean,
        disabled: Boolean = false,
        klibWarningExpected: Boolean = warningExpected,
    ) {
        val disableProperty = ComposeProperties.DISABLE_LIBRARY_COMPATIBILITY_CHECK
        val additionalArgs = if (disabled) arrayOf("-P${disableProperty}=true") else emptyArray()

        gradle("jvmMainClasses", *additionalArgs).checks {
            if (disabled) {
                check.taskSkipped(":checkJvmMainComposeLibrariesCompatibility")
            } else {
                check.taskSuccessful(":checkJvmMainComposeLibrariesCompatibility")
            }
            if (warningExpected) check.logContains(warningMessage) else check.logDoesntContain(warningMessage)
        }

        gradle("wasmJsMainClasses", *additionalArgs).checks {
            if (disabled) {
                check.taskSkipped(":checkWasmJsMainComposeLibrariesCompatibility")
            } else {
                check.taskSuccessful(":checkWasmJsMainComposeLibrariesCompatibility")
            }
            if (klibWarningExpected) check.logContains(warningMessage) else check.logDoesntContain(warningMessage)
        }

        if (currentOS == OS.MacOS) {
            gradle("compileKotlinIosSimulatorArm64", *additionalArgs).checks {
                if (disabled) {
                    check.taskSkipped(":checkIosSimulatorArm64MainComposeLibrariesCompatibility")
                } else {
                    check.taskSuccessful(":checkIosSimulatorArm64MainComposeLibrariesCompatibility")
                }
                if (klibWarningExpected) check.logContains(warningMessage) else check.logDoesntContain(warningMessage)
            }
        }
    }
}

// lifecycle-viewmodel-compose:2.8.3 transitively pulls old compose.ui:1.6.11,
// which in turn depends on skiko:0.8.4.
private const val OLD_COMPOSE_DEPENDENCY = "org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.8.3"
private const val OLD_SKIKO_DEPENDENCY = "org.jetbrains.skiko:skiko:0.8.4"
