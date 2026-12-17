import java.net.URI

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Matches app/src/main/res/xml/network_security_config.xml, which denies
// cleartext globally and permits it only for exact 127.0.0.1 loopback.
fun isAllowedRoutingEndpoint(url: String): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase()
    val host = uri.host
    return (scheme == "https" && !host.isNullOrBlank()) ||
        (scheme == "http" && host == "127.0.0.1")
}

// Remote routing is opt-in. The default empty endpoint keeps the app local-only:
// no origin/destination ever leaves the device unless an operator builds with
// -Pintellitrip.otpEndpoint=https://their-otp.example.org. This is deliberately a
// build-time property, not a user-facing toggle: a rider should not be able to
// accidentally send their location to an unconfigured third party.
val otpEndpoint: String = (project.findProperty("intellitrip.otpEndpoint") as String?)
    ?.trim()
    .orEmpty()
require(otpEndpoint.isEmpty() || isAllowedRoutingEndpoint(otpEndpoint)) {
    "intellitrip.otpEndpoint must be an https:// URL or http://127.0.0.1 loopback URL, got '$otpEndpoint'"
}

// MOTIS/Transitous (R9) is opt-in like the OTP endpoint: the default empty
// endpoint keeps the app local-only, and the provider is a fallback/online
// leg in HybridRoutingProvider, never the primary. An operator builds with
// -Pintellitrip.motisEndpoint=https://api.transitous.org (community instance,
// usage policy, no SLA; Twin Cities GTFS/GTFS-RT coverage unverified).
val motisEndpoint: String = (project.findProperty("intellitrip.motisEndpoint") as String?)
    ?.trim()
    .orEmpty()
require(motisEndpoint.isEmpty() || isAllowedRoutingEndpoint(motisEndpoint)) {
    "intellitrip.motisEndpoint must be an https:// URL or http://127.0.0.1 loopback URL, got '$motisEndpoint'"
}

// GraphHopper (R8) is opt-in like the OTP endpoint: the default empty
// location keeps the app exactly as it is — no graph ships in-repo and no
// engine is constructed. An operator builds with
// -Pintellitrip.graphHopperLocation=<device path to a prebuilt graph> and
// optionally -Pintellitrip.graphHopperOsmFile=<OSM PBF to import on first
// run>. These are device paths, not URLs: the engine reads them on-device.
// This is deliberately a build-time property, not a user-facing toggle.
val graphHopperLocation: String = (project.findProperty("intellitrip.graphHopperLocation") as String?)
    ?.trim()
    .orEmpty()
val graphHopperOsmFile: String = (project.findProperty("intellitrip.graphHopperOsmFile") as String?)
    ?.trim()
    .orEmpty()

android {
    namespace = "com.intellitrip"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.intellitrip"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField(
            "String",
            "OTP_ENDPOINT",
            "\"${otpEndpoint.replace("\\", "\\\\").replace("\"", "\\\"")}\"",
        )
        buildConfigField(
            "String",
            "MOTIS_ENDPOINT",
            "\"${motisEndpoint.replace("\\", "\\\\").replace("\"", "\\\"")}\"",
        )
        buildConfigField(
            "String",
            "GRAPH_HOPPER_LOCATION",
            "\"${graphHopperLocation.replace("\\", "\\\\").replace("\"", "\\\"")}\"",
        )
        buildConfigField(
            "String",
            "GRAPH_HOPPER_OSM_FILE",
            "\"${graphHopperOsmFile.replace("\\", "\\\\").replace("\"", "\\\"")}\"",
        )
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Shrinking is on only for release. The rules live in proguard-rules.pro and are
    // deliberately conservative: the Atlas modules use no reflection, so every entry
    // there exists for MapLibre's native layer or Retrofit's generic signatures.
    signingConfigs {
        // Release signing is opt-in via environment variables; without them the
        // release build stays unsigned on purpose, so a debug-signed artifact
        // can never be mistaken for a release one. See docs/RELEASE.md.
        create("releaseFromEnv") {
            val envFile = System.getenv("KEYSTORE_FILE")
            val envStorePw = System.getenv("KEYSTORE_PASSWORD")
            val envAlias = System.getenv("KEY_ALIAS")
            val envKeyPw = System.getenv("KEY_PASSWORD")
            if (envFile != null && envStorePw != null && envAlias != null && envKeyPw != null) {
                storeFile = file(envFile)
                storePassword = envStorePw
                keyAlias = envAlias
                keyPassword = envKeyPw
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Only wired when KEYSTORE_FILE etc. are set; otherwise unsigned.
            if (System.getenv("KEYSTORE_FILE") != null) {
                signingConfig = signingConfigs.getByName("releaseFromEnv")
            }
        }
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
    }
    kotlinOptions { jvmTarget = "17" }
    compileOptions {
        // Core library desugaring, enabled deliberately rather than to fix one
        // occurrence. `java.time` is available from API 26, but the wider `java.time`
        // surface is not: `LocalDate.ofInstant`, for instance, needs API 34 and throws
        // NoSuchMethodError at runtime on an older device. Two such bugs already
        // shipped this way — `Files.readString` in the GTFS and basemap stores, caught
        // only by the instrumented suite — and lint surfaces them one at a time, which
        // is the worst possible time to find out.
        //
        // Desugaring makes the JDK API surface available back to minSdk, so the whole
        // class of defect stops existing rather than being rediscovered per call site.
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.6.2")
    // kotlinx-datetime serializers reference kotlinx-serialization-core; R8
    // fails release on the missing class without it explicitly.
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-core:1.8.0")
    implementation(project(":core:atlas-domain"))
    implementation(project(":core:atlas-contracts"))
    implementation(project(":core:atlas-gtfs-realtime"))
    implementation(project(":core:atlas-gtfs-static"))
    implementation(project(":core:atlas-map"))
    implementation(project(":core:atlas-map-android"))
    implementation(project(":core:atlas-weather"))
    implementation(project(":core:atlas-scope"))
    implementation(project(":core:atlas-offline"))
    implementation(project(":core:atlas-routing"))
    implementation(project(":core:atlas-engine"))

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    // GlideLoopGateTest runs on virtual time; version matches the
    // kotlinx-coroutines-android 1.9.0 implementation dep above and the
    // core/atlas-engine commonTest precedent.
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")

    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.ext:junit-ktx:1.2.1")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.09.03"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
