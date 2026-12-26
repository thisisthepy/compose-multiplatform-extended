/*
 * Copyright 2026 thisisthepy and respective authors and developers.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE.txt file.
 */

package org.jetbrains.compose.desktop.application.extended

import org.jetbrains.compose.internal.utils.OS
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class VelopackTest {
    private fun pack(os: OS, msi: Boolean = true, channel: String? = null, identity: String? = null) = VelopackPack.pack(
        os = os, packId = "hello", version = "1.2.0", packDir = File("/app"), mainExe = "hello.exe", title = "Hello World",
        authors = "Example", runtime = "win-x64", channel = channel, icon = File("/icon.ico"), releaseNotes = null, msi = msi,
        signIdentity = identity, entitlements = null, keychain = null, extra = listOf("--delta", "None"), output = File("/out"),
    )

    private fun List<String>.valueOf(option: String) = indexOf(option).let { if (it < 0) null else this[it + 1] }

    @Test
    fun theVersionIsCompletedToSemVer() {
        assertEquals("1.0.0", VelopackPack.version("1"))
        assertEquals("1.2.0", VelopackPack.version("1.2"))
        assertEquals("1.2.3-beta.1+7", VelopackPack.version("1.2.3-beta.1+7"))
        assertEquals("2026.1.0", VelopackPack.version("2026.01.0"))
    }

    @Test
    fun aVersionVelopackDoesNotTakeIsRefused() {
        for (version in listOf("1.2.3.4", "v1.0", "1..2", "")) {
            assertThrows(IllegalStateException::class.java) { VelopackPack.version(version) }
        }
    }

    @Test
    fun theIdComesFromThePackageNameAndAWrongOneIsRefused() {
        assertEquals("Hello_World", VelopackPack.packId(null, "Hello World"))
        assertEquals("org.example.hello", VelopackPack.packId("org.example.hello", "Hello"))
        assertThrows(IllegalStateException::class.java) { VelopackPack.packId("a b", "Hello") }
        assertThrows(IllegalStateException::class.java) { VelopackPack.packId(null, "한글") }
    }

    @Test
    fun vpkGetsAnEntitlementsFileWithTheExtensionItTakes(@TempDir work: File) {
        val plist = work.resolve("default-entitlements.plist").apply { writeText("<plist/>") }
        val taken = VelopackPack.entitlements(plist, work.resolve("tmp"))
        assertEquals("default-entitlements.entitlements", taken.name)
        assertEquals("<plist/>", taken.readText())
        assertEquals(taken, VelopackPack.entitlements(taken, work))
    }

    @Test
    fun theRuntimeNamesTheSystemAndTheCpu() {
        assertEquals("win-x64", VelopackPack.runtime(OS.Windows, "mingwX64"))
        assertEquals("osx-arm64", VelopackPack.runtime(OS.MacOS, "aarch64"))
        assertEquals("linux-arm64", VelopackPack.runtime(OS.Linux, "linuxArm64"))
        assertEquals("linux-x64", VelopackPack.runtime(OS.Linux, "amd64"))
    }

    @Test
    fun windowsGetsAnMsiUnlessItIsTurnedOff() {
        assertTrue("--msi" in pack(OS.Windows))
        assertFalse("--msi" in pack(OS.Windows, msi = false))
        assertFalse("--msi" in pack(OS.Linux))
        assertEquals("hello.exe", pack(OS.Windows).valueOf("--mainExe"))
    }

    @Test
    fun macOSIsSignedAndHasNoInstallerOfVelopacks() {
        val args = pack(OS.MacOS, identity = "-")
        assertEquals("-", args.valueOf("--signAppIdentity"))
        assertTrue("--noInst" in args)
        assertEquals("hello.exe", args.valueOf("--mainExe"), "vpk looks for the package id's name otherwise")
        assertFalse("--signAppIdentity" in pack(OS.Linux, identity = "-"))
    }

    @Test
    fun theMacOSExecutableIsTheOneTheBundleNames() {
        val plist = """
            <dict>
              <key>CFBundleName</key> <string>Hello</string>
              <key>CFBundleExecutable</key>
              <string>hello-bundles</string>
            </dict>
        """
        assertEquals("hello-bundles", VelopackPack.bundleExecutable(plist))
        assertThrows(IllegalStateException::class.java) { VelopackPack.bundleExecutable("<dict></dict>") }
    }

    @Test
    fun theChannelIsNamedOnlyWhenItIsSetAndTheUsersOptionsComeLast() {
        assertFalse("--channel" in pack(OS.Linux))
        assertEquals("beta", pack(OS.Linux, channel = "beta").valueOf("--channel"))
        assertEquals(listOf("--delta", "None"), pack(OS.Linux).takeLast(2))
        val download = VelopackPack.download("https://example.org/feed", "beta", File("/out"))
        assertEquals(listOf("download", "http"), download.take(2))
        assertEquals("beta", download.valueOf("--channel"))
        assertTrue("--allowEmptyChannel" in download)
    }

    @Test
    fun theLauncherStartsTheExecutableBelowItAndPassesTheArguments() {
        assertEquals("#!/bin/sh\nexec \"\$(dirname \"\$(readlink -f \"\$0\")\")/bin/hello\" \"\$@\"\n", VelopackPack.launcher("bin/hello"))
    }
}
