plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    id("org.thisisthepy.compose")
}

kotlin {
    macosArm64 { binaries.executable { entryPoint = "main" } }
    sourceSets.macosMain.dependencies {
        implementation("org.thisisthepy.compose.foundation:foundation:COMPOSE_VERSION_PLACEHOLDER")
        // Built against org.jetbrains.compose.foundation 1.12.0.
        implementation("io.coil-kt.coil3:coil-compose-core:3.6.0")
    }
}
