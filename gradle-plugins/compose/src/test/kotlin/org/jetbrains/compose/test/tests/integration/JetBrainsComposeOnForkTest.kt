/*
 * Copyright 2026 thisisthepy and respective authors and developers.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE.txt file.
 */

package org.jetbrains.compose.test.tests.integration

import org.jetbrains.compose.internal.utils.OS
import org.jetbrains.compose.internal.utils.currentOS
import org.jetbrains.compose.test.utils.GradlePluginTestBase
import org.jetbrains.compose.test.utils.TestProject
import org.jetbrains.compose.test.utils.checks
import org.jetbrains.compose.test.utils.modify
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test

/**
 * A library built against JetBrains' Compose runs on this fork's: its org.jetbrains.compose
 * modules are resolved as the fork's at the plugin's version. Without that, JetBrains' lifecycle
 * (built against org.jetbrains.compose.ui 1.6.11) put a second Compose UI on the classpath next
 * to the fork's (compose-multiplatform-extended#78).
 */
class JetBrainsComposeOnForkTest : GradlePluginTestBase() {
    // material-icons-extended is a module JetBrains publishes and the fork does not, and it names
    // org.jetbrains.compose.ui:ui 1.7.3. JetBrains' lifecycle-viewmodel-compose names JetBrains'
    // runtime at a version that follows the Compose in use, so no version of it is checked.
    private fun TestProject.addJetBrainsComposeLibraries() {
        file("build.gradle").modify {
            it.replace(
                "implementation compose.desktop.currentOs",
                "implementation compose.desktop.currentOs\n" +
                    "    implementation \"org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.8.3\"\n" +
                    "    implementation \"org.jetbrains.compose.material:material-icons-extended:1.7.3\"",
            )
        }
    }

    private val forkVersion get() = defaultTestEnvironment.composeVersion

    @Test
    fun jetBrainsComposeModulesResolveToTheForks() = with(testProject("application/jvm")) {
        addJetBrainsComposeLibraries()
        gradle("dependencies", "--configuration", "runtimeClasspath").checks {
            check.logContains("org.jetbrains.compose.ui:ui:1.7.3 -> org.thisisthepy.compose.ui:ui:$forkVersion")
            check.logContains(" -> org.thisisthepy.compose.runtime:runtime:$forkVersion")
            // No JetBrains' Compose library is left beside the fork's.
            check.logDoesntContain("org.jetbrains.compose.ui:ui-desktop:")
            check.logDoesntContain("org.jetbrains.compose.runtime:runtime-desktop:")
            // What only JetBrains publishes stays JetBrains'.
            check.logContains("org.jetbrains.compose.material:material-icons-extended:1.7.3")
            check.logDoesntContain("material-icons-extended:1.7.3 -> org.thisisthepy")
        }
    }

    @Test
    fun theSubstitutionCanBeTurnedOff() = with(testProject("application/jvm")) {
        addJetBrainsComposeLibraries()
        file("gradle.properties").appendText("\norg.thisisthepy.compose.substituteJetBrainsCompose=false\n")
        gradle("dependencies", "--configuration", "runtimeClasspath").checks {
            check.logContains("org.jetbrains.compose.ui:ui-desktop:1.7.3")
            check.logDoesntContain(" -> org.thisisthepy.compose.ui:ui")
        }
    }

    /** Coil's klib names JetBrains' modules; without the change to it the call into ui-unit is an IrLinkageError. */
    @Test
    fun aLibraryBuiltOnJetBrainsKlibsRunsOnMacosNative() {
        Assumptions.assumeTrue(currentOS == OS.MacOS)
        with(testProject("misc/jetBrainsLibraryOnNative")) {
            gradle("dependencies", "--configuration", "macosArm64CompileKlibraries").checks {
                check.logContains(" -> org.thisisthepy.compose.ui:ui:$forkVersion")
                check.logDoesntContain("org.jetbrains.compose.ui:ui-macosarm64:")
            }
            gradle("runDebugExecutableMacosArm64").checks {
                check.logContains("coil on the fork: ok")
            }
        }
    }
}
