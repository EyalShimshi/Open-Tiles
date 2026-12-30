plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

/** The Android app's sources the web version shares: the analysis and the game rules. */
val shared = "../../app/src/main/java/io/github/eyalshimshi/opentiles"

/** The one file of the app's audio/ the web shares (the built-in song), in a source folder of its own. */
val sharedAudio by tasks.registering(Sync::class) {
    from("$shared/audio") { include("DemoSong.kt") }
    into(layout.buildDirectory.dir("shared/audio"))
}

kotlin {
    js {
        outputModuleName.set("opentiles-engine")
        browser {
            // The engine's tests run on Node (jsNodeTest); the browser is tested with the site.
            testTask { enabled = false }
        }
        nodejs {
            // Analyzing a song takes a few seconds.
            testTask { useMocha { timeout = "60s" } }
        }
        useEsModules()
        binaries.library()
        generateTypeScriptDefinitions()
    }
    sourceSets {
        jsMain {
            kotlin.srcDir("$shared/analysis")
            kotlin.srcDir("$shared/game")
            kotlin.srcDir(sharedAudio)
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