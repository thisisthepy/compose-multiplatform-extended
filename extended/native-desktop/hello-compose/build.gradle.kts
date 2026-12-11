// A Kotlin/Native program with Compose in it, built from the Compose this fork publishes on Maven
// Central. It draws text off screen and checks that ink landed, so it needs no window and no
// display. On Windows the plugin relinks Kotlin/Native's mingwX64 output with MSVC, together with
// the MSVC half of skiko (its msvc zip), so the file you run is one MSVC-linked .exe with Skia in it.
//
//   ./gradlew linkReleaseExecutableMingwX64     (Windows)
//   ./gradlew linkReleaseExecutableLinuxX64     (Linux)
//   ./gradlew linkReleaseExecutableMacosArm64   (macOS)
//
// Kotlin has to be at least the version the Compose klibs were compiled with (2.4.20 for
// 1.13.0-rc01-ext.2): a klib from a newer compiler does not link.
plugins {
    kotlin("multiplatform") version "2.4.20"
    kotlin("plugin.compose") version "2.4.20"
    id("org.thisisthepy.kotlin.native.desktop") version "0.1.0-extended-dev"
}

val compose = "1.13.0-rc01-ext.2"

kotlin {
    val host = System.getProperty("os.name")
    val arch = System.getProperty("os.arch")
    val target = when {
        host.startsWith("Mac") && arch == "aarch64" -> macosArm64()
        host.startsWith("Linux") && arch != "aarch64" -> linuxX64()
        host.startsWith("Windows") -> mingwX64()
        else -> error("no Compose Kotlin/Native target for $host $arch in this sample")
    }
    target.binaries {
        executable {
            baseName = "hello-compose"
            entryPoint = "hellocompose.main"
            // Skia on Linux finds fonts through fontconfig, and Kotlin/Native's sysroot does not
            // carry it: link the host's copy (libfontconfig1-dev on Debian and Ubuntu).
            if (target.name == "linuxX64") {
                linkerOpts("-L/usr/lib/x86_64-linux-gnu", "-lfontconfig")
            }
        }
    }
    sourceSets.nativeMain {
        dependencies {
            implementation("org.thisisthepy.compose.runtime:runtime:$compose")
            implementation("org.thisisthepy.compose.foundation:foundation:$compose")
            implementation("org.thisisthepy.compose.ui:ui:$compose")
        }
    }
}
