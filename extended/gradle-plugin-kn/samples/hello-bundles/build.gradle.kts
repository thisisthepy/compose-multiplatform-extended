// The smallest Compose desktop application, packaged as the two store formats the extended
// plugin adds: a Flatpak on Linux, an unsigned MSIX on Windows.
// The extended-bundles workflow builds it. Run the task of your OS:
//   ./gradlew packageFlatpak   (Linux)
//   ./gradlew packageMsix      (Windows)
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.4.20"
    kotlin("plugin.compose") version "2.4.20"
    id("org.thisisthepy.compose") version "1.13.0-rc01-ext.2-dev"
}

version = "1.0.0"

dependencies {
    implementation(compose.desktop.currentOs)
    implementation("org.thisisthepy.compose.material3:material3:1.13.0-rc01-ext.2")
}

compose.desktop.application {
    mainClass = "hello.MainKt"
    nativeDistributions {
        packageName = "hello-bundles"
        packageVersion = providers.gradleProperty("appVersion").orNull ?: "1.0.0"
        description = "A window with a button that counts how many times it was pressed, packaged by the Compose Multiplatform Extended plugin."
        vendor = "Example"
        targetFormats(TargetFormat.Flatpak, TargetFormat.Msix)
        linux {
            appCategory = "Utility"
            flatpak {
                appId = "io.github.thisisthepy.HelloBundles"
                summary = "A window with a button"
                developerName = "Example"
                homepage = "https://github.com/thisisthepy/compose-multiplatform-extended"
                // ./gradlew packageFlatpakRepository: the workflow serves the directory itself.
                repository {
                    url = "http://127.0.0.1:8765"
                    gpgKey = providers.environmentVariable("FLATPAK_GPG_KEY").orNull
                    gpgHome = providers.environmentVariable("FLATPAK_GPG_HOME").orNull?.let(::File)
                }
            }
        }
        windows {
            msix {
                publisher = "CN=Example"
            }
        }
    }
}
