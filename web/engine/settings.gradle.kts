// The tile engine for the web version (web/app): the very same analysis/ and game/ sources as the
// Android app, compiled to JavaScript. Kept apart from the Android build, so either can change
// its tools alone. Versions come from the app's catalog (gradle/libs.versions.toml).
pluginManagement {
    repositories {
        mavenCentral()
        google()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
    versionCatalogs {
        create("libs") {
            from(files("../../gradle/libs.versions.toml"))
        }
    }
}

rootProject.name = "opentiles-engine"