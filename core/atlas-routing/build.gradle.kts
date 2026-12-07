import org.gradle.api.publish.maven.MavenPublication
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("maven-publish")
}

// SDK publishing: the root build.gradle.kts `maven` publication is disabled
// for this KMP module (java-library is incompatible with KMP). Publish the
// KMP variants with SDK coordinates so `publishAtlasToLocalRepo` picks this
// module up via `publishAllPublicationsToAtlasLocalRepository`. Keep version
// in sync with root `atlasVersion` (0.2.0). With Kotlin 2.1.20 the
// `kotlinMultiplatform` metadata publication resolves (2.0.20 rejected the
// 2.1.0 stdlib klib).
publishing {
    publications {
        // `withType` (not `named`): KMP creates publications lazily, after
        // this block, so `named` fails with "not found". Variant artifactIds
        // stay suffixed (`-jvm`, `-wasmJs`); only the main module gets the
        // bare id consumers resolve.
        withType<MavenPublication> {
            groupId = "com.intellitrip.atlas"
            version = providers.gradleProperty("atlasVersion").get()
            when (name) {
                "kotlinMultiplatform" -> artifactId = "atlas-routing"
                "jvm" -> artifactId = "atlas-routing-jvm"
                "wasmJs" -> artifactId = "atlas-routing-wasmJs"
            }
        }
    }
    repositories {
        maven {
            name = "atlasLocal"
            url = uri(rootProject.layout.buildDirectory.dir("atlas-maven"))
        }
    }
}

kotlin {
    jvmToolchain(17)
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser { commonWebpackConfig { outputFileName = "atlas-routing.js" } }
        binaries.library()
    }
    // No `withJava()` needed: KMP 2.1 always configures the java component
    // for Maven publishing (deprecation warning otherwise).
    jvm()

    sourceSets {
        val commonMain by getting {
            dependencies {
                implementation(project(":core:atlas-domain"))
                implementation(project(":core:atlas-contracts"))
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
                implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.6.2")
            }
        }
        val jvmMain by getting {
            dependencies {
                // Runtime for datetime serializers on JVM/Android (R8 needs it).
                // JVM-only: serialization-core in commonMain breaks wasm compile.
                api("org.jetbrains.kotlinx:kotlinx-serialization-core:1.8.0")
                // R8: GraphHopper embeddable engine (Apache-2.0, same license
                // as Metro), JVM/Android only — the provider lives in jvmMain
                // and commonMain/WasmJs never see it. Pinned to 11.1, NOT the
                // latest 12.0-pre2: 12.x ships Java 25 bytecode (class major
                // 69) which D8 cannot dex ("Unsupported class file major
                // version 69", mergeExtDexDebug red), and its transitive
                // kotlin-stdlib 2.2.21 / osm-legal-default-speeds 1.5
                // (Kotlin 2.3.0 metadata) are rejected by this project's
                // Kotlin 2.1.20 compiler. 11.1 is Java 17 bytecode (major
                // 61, dexable) with kotlin-stdlib 1.6.20 / osm-legal 1.4
                // (Kotlin 1.8 metadata) — both accepted. The wired API was
                // verified identical at HEAD 4a0064b4, 12.0-pre2 and 11.1
                // (see the GraphHopperRoutingProvider KDoc).
                // graphhopper-web-api (GHRequest/GHResponse) arrives
                // transitively via core.
                // Exclude org.jetbrains.kotlin: core is pure Java (no .kt
                // files) and only drags kotlin-stdlib in for client-hc /
                // okhttp; the project's own 2.1.20 stdlib stays on the
                // classpath. (GraphHopper's own POM does the same for
                // osm-legal: "force older but same kotlin".)
                implementation("com.graphhopper:graphhopper-core:11.1") {
                    exclude(group = "org.jetbrains.kotlin")
                }
            }
        }
        val wasmJsMain by getting
        val commonTest by getting {
            dependencies {
                implementation(kotlin("test"))
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
            }
        }
        val jvmTest by getting {
            dependencies {
                // Test-only: lets the real-feed latency guard build a real
                // network. atlas-gtfs-static is still JVM-only, so this dep
                // belongs to jvmTest rather than commonTest.
                implementation(project(":core:atlas-gtfs-static"))
            }
        }
    }
}

tasks.withType<Test>().configureEach {
    maxHeapSize = "2g"
    System.getProperty("intellitrip.gtfs.fixture")?.let { path ->
        systemProperty("intellitrip.gtfs.fixture", path)
    }
}
