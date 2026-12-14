// The plain JVM way to ship: an ordinary Compose desktop application, packaged with jpackage
// into a self-contained app image. It is the baseline the native-image and Kotlin/Native
// samples are compared against.
plugins {
    kotlin("jvm") version "2.4.20"
    kotlin("plugin.compose") version "2.4.20"
    id("org.thisisthepy.compose") version "1.13.0-rc01-ext.2-dev"
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation("org.thisisthepy.compose.material3:material3:1.13.0-rc01-ext.2")
}

compose.desktop.application {
    mainClass = "hello.MainKt"
    nativeDistributions {
        packageName = "hello-jvm"
        packageVersion = "1.0.0"
    }
}
