plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.plugin.serialization)
    // Not published yet: see mavenPublishing at the end of this file.
    // alias(libs.plugins.mavenPublish)
}

kotlin {
    jvmToolchain(findProperty("jvm.toolchain")!!.toString().toInt())

    jvm()

    android {
        namespace = "org.kodein.arch.vie.timemachine.client"
        compileSdk = findProperty("android.compileSdk")!!.toString().toInt()
        minSdk = findProperty("android.minSdk")!!.toString().toInt()
    }

    iosArm64()
    iosSimulatorArm64()

    js {
        browser()
    }

    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs {
        browser()
    }

    explicitApi()

    sourceSets {
        commonMain.dependencies {
            api(projects.timemachine.vieTimemachineShared)

            // TimeMachine.middleware() returns a VIEMiddleware, so vie-mvi is part of this module's
            // public signatures.
            api(projects.vieMvi)

            // Core holds the WebSockets plugin: ktor-client-websockets is an empty shim.
            //
            // The probe names its engine (timeMachineEngine) rather than let ktor discover the host
            // app's, whatever its WebSocket support. An engine dependency also registers itself for the
            // host app's own HttpClient(), and CIO's priority (0.0) is below every other engine's: it
            // never replaces the app's default.
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.cio)

            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.coroutines)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(projects.vieTest)
        }
        jvmTest.dependencies {
            implementation(libs.ktor.server.cio)
            implementation(libs.ktor.server.websockets)
        }
    }

    compilerOptions {
        optIn.addAll(
            "kotlinx.serialization.ExperimentalSerializationApi",
            "kotlin.concurrent.atomics.ExperimentalAtomicApi",
        )
    }
}

// TimeMachine is still in development: this module keeps its published name, and will be
// published, with the plugin commented out above, once it is ready.
// mavenPublishing {
//     pom {
//         name = "vie-timemachine-client"
//         description = "VIE TimeMachine client"
//     }
// }
