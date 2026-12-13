// The smallest Compose desktop application, packaged as the two store formats the extended
// plugin adds: a Flatpak on Linux, an unsigned MSIX on Windows.
// The extended-bundles workflow builds it. Run the task of your OS:
//   ./gradlew packageFlatpak   (Linux)
//   ./gradlew packageMsix      (Windows)
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm") version "2.2.20"
    kotlin("plugin.compose") version "2.2.20"
    id("org.thisisthepy.compose") version "1.11.1-ext.1-dev"
}

version = "1.0.0"

// Java and Kotlin compile for the same JVM whatever JDK runs the build: Kotlin 2.2.20 has no JVM 25 target, and on
// JDK 25 it falls back to 24 while Java stays at 25, which Gradle refuses.
java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}
kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation("org.thisisthepy.compose.material3:material3:1.11.1-ext.1")
}

compose.desktop.application {
    mainClass = "hello.MainKt"
    nativeDistributions {
        packageName = "hello-bundles"
        packageVersion = "1.0.0"
        description = "A window with a button."
        vendor = "Example"
        targetFormats(TargetFormat.Flatpak, TargetFormat.Msix)
        linux {
            appCategory = "Utility"
            flatpak {
                appId = "io.github.thisisthepy.HelloBundles"
                summary = "A window with a button"
                developerName = "Example"
            }
        }
        windows {
            msix {
                publisher = "CN=Example"
            }
        }
    }
}
