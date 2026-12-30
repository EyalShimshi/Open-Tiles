plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

/** The Android app's sources the web version shares: the analysis and the game rules. */
val shared = "../../app/src/main/java/io/github/eyalshimshi/opentiles"

kotlin {
    js {
        outputModuleName.set("opentiles-engine")
        browser()
        nodejs()
        useEsModules()
        binaries.library()
        generateTypeScriptDefinitions()
    }
    sourceSets {
        jsMain {
            kotlin.srcDir("$shared/analysis")
            kotlin.srcDir("$shared/game")
            // Android only: ONNX Runtime for Java, and files on the phone's storage.
            kotlin.exclude("**/BeatThisModel.kt", "**/SongSoundsFile.kt")
            dependencies {
                implementation(libs.kotlinx.serialization.json)
            }
        }
        jsTest {
            dependencies {
                implementation(kotlin("test"))
            }
        }
    }
}