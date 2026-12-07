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
                // and commonMain/WasmJs never see it. 12.0-pre2 is the latest
                // published release; HEAD is an unreleased 12.0-SNAPSHOT, and
                // the API wired to was verified identical in both (see the
                // GraphHopperRoutingProvider KDoc). graphhopper-web-api
                // (GHRequest/GHResponse) arrives transitively via core.
                // Exclude org.jetbrains.kotlin: core is pure Java (no .kt
                // files) and only drags kotlin-stdlib 2.2.21 in for
                // client-hc/okhttp — but this project compiles with Kotlin
                // 2.1.20, whose compiler rejects the newer stdlib metadata
                // ("Incompatible classes were found in dependencies",
                // compileKotlinJvm red on the first push). The project's own
                // 2.1.20 stdlib stays on the classpath; GraphHopper's own
                // POM does the same ("force older but same kotlin").
                implementation("com.graphhopper:graphhopper-core:12.0-pre2") {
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
