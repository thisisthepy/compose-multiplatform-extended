/*
 * Copyright 2026 thisisthepy and respective authors and developers.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE.txt file.
 */

package org.jetbrains.compose.test.tests.unit

import org.jetbrains.compose.internal.forkPublishes
import org.jetbrains.compose.internal.replacedOnKlibPlatforms
import org.jetbrains.compose.internal.replacesJetBrainsCompose
import org.junit.jupiter.api.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * annotation-internal and collection-internal exist under the fork's group on its 1.11 line
 * only. From 1.13 the fork's Compose names JetBrains' own, so they are not replaced.
 */
class ForkInternalModulesTest {
    @Test
    fun theFork111LinePublishesThem() {
        assertTrue(forkPublishes("collection-internal", "collection", "1.11.1-ext.6"))
        assertTrue(forkPublishes("annotation-internal", "annotation", "1.11.1-ext.3-dev"))
    }

    @Test
    fun from113TheyAreJetBrainsOwn() {
        assertFalse(forkPublishes("collection-internal", "collection", "1.13.0-rc01-ext.2"))
        assertFalse(forkPublishes("annotation-internal", "annotation", "1.13.0-rc01-ext.2-dev"))
        assertFalse(forkPublishes("collection-internal", "collection", "1.14.0-ext.1"))
        assertFalse(forkPublishes("collection-internal", "collection", "2.0.0-ext.1"))
    }

    @Test
    fun aVersionThatCannotBeReadIsNotReplaced() {
        assertFalse(forkPublishes("collection-internal", "collection", "snapshot"))
    }

    /** material-icons-extended is JetBrains' alone, platform modules included; the fork has material-icons-core from 1.13. */
    @Test
    fun theMaterialIconsFollowWhatTheForkPublishes() {
        for (version in listOf("1.11.1-ext.6", "1.13.0-rc01-ext.2")) {
            assertFalse(forkPublishes("material", "material-icons-extended", version))
            assertFalse(forkPublishes("material", "material-icons-extended-desktop", version))
            assertTrue(forkPublishes("material", "material", version))
            assertTrue(forkPublishes("material", "material-ripple", version))
        }
        assertFalse(forkPublishes("material", "material-icons-core", "1.11.1-ext.6"))
        assertFalse(forkPublishes("material", "material-icons-core-desktop", "1.11.1-ext.6"))
        assertTrue(forkPublishes("material", "material-icons-core", "1.13.0-rc01-ext.2"))
        assertTrue(forkPublishes("material", "material-icons-core-desktop", "1.13.0-rc01-ext.2"))
    }

    @Test
    fun whatTheForkDoesNotBuildIsNeverReplaced() {
        assertFalse(forkPublishes("components", "components-ui-tooling-preview", "1.13.0-rc01-ext.2"))
        assertFalse(forkPublishes("components", "components-splitpane", "1.13.0-rc01-ext.2"))
        assertFalse(forkPublishes("html", "html-core", "1.13.0-rc01-ext.2"))
        assertTrue(forkPublishes("ui", "ui", "1.13.0-rc01-ext.2"))
    }

    /** extended/components builds it from 1.13; its klibs are the ones that depend on Compose's. */
    @Test
    fun componentsResourcesIsTheForksFrom113() {
        assertTrue(forkPublishes("components", "components-resources", "1.13.0-rc01-ext.2"))
        assertTrue(forkPublishes("components", "components-resources-wasmJs", "1.13.0-rc01-ext.2"))
        assertTrue(forkPublishes("components", "components-resources-iosArm64", "1.13.0-rc01-ext.2-dev"))
        assertFalse(forkPublishes("components", "components-resources", "1.11.1-ext.6"))
        // Replaced on every platform, the klib ones included: nothing else is.
        assertTrue(replacedOnKlibPlatforms("components"))
        assertFalse(replacedOnKlibPlatforms("ui"))
        assertFalse(replacedOnKlibPlatforms("runtime"))
    }

    /** A klib is linked by module name: jar platforms, and Kotlin/Native, where the names are changed. */
    @Test
    fun jarPlatformsAndNativeAreReplaced() {
        assertTrue(replacesJetBrainsCompose(null))
        assertTrue(replacesJetBrainsCompose("jvm"))
        assertTrue(replacesJetBrainsCompose("androidJvm"))
        assertTrue(replacesJetBrainsCompose("native"))
        assertFalse(replacesJetBrainsCompose("wasm"))
        assertFalse(replacesJetBrainsCompose("js"))
        assertFalse(replacesJetBrainsCompose("common"))
    }
}
