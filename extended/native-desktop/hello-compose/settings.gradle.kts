pluginManagement {
    repositories {
        // org.thisisthepy.kotlin.native.desktop, published by the workflow from gradle-plugins.
        mavenLocal()
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}
dependencyResolutionManagement {
    repositories {
        // The core fork's Compose (org.thisisthepy.compose.*) comes from Maven Central, not from a
        // local build.
        mavenCentral()
        google()
    }
}
rootProject.name = "hello-compose"
