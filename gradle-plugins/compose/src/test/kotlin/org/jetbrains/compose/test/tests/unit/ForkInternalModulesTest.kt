/*
 * Copyright 2026 thisisthepy and respective authors and developers.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE.txt file.
 */

package org.jetbrains.compose.test.tests.unit

import org.jetbrains.compose.internal.forkPublishesInternalModules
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
        assertTrue(forkPublishesInternalModules("1.11.1-ext.6"))
        assertTrue(forkPublishesInternalModules("1.11.1-ext.3-dev"))
    }

    @Test
    fun from113TheyAreJetBrainsOwn() {
        assertFalse(forkPublishesInternalModules("1.13.0-rc01-ext.2"))
        assertFalse(forkPublishesInternalModules("1.13.0-rc01-ext.2-dev"))
        assertFalse(forkPublishesInternalModules("1.14.0-ext.1"))
        assertFalse(forkPublishesInternalModules("2.0.0-ext.1"))
    }

    @Test
    fun aVersionThatCannotBeReadIsNotReplaced() {
        assertFalse(forkPublishesInternalModules("snapshot"))
    }

    /** A klib is linked by module name, so only jar platforms take the fork's modules for JetBrains'. */
    @Test
    fun onlyJarPlatformsAreReplaced() {
        assertTrue(replacesJetBrainsCompose(null))
        assertTrue(replacesJetBrainsCompose("jvm"))
        assertTrue(replacesJetBrainsCompose("androidJvm"))
        assertFalse(replacesJetBrainsCompose("native"))
        assertFalse(replacesJetBrainsCompose("wasm"))
        assertFalse(replacesJetBrainsCompose("js"))
        assertFalse(replacesJetBrainsCompose("common"))
    }
}
