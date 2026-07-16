import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.plugin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.baselineprofile)
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}
val gatewayApiKey = providers.gradleProperty("awwal.gateway.apiKey").getOrElse("")
val gatewayUrlOverride = providers.gradleProperty("awwal.gateway.url").getOrElse("")
val defaultGatewayUrl = gatewayUrlOverride.ifBlank { "http://10.0.2.2:3000" }
val cloudUrl = providers.gradleProperty("awwal.cloud.url")
    .getOrElse("https://cloud.awwal.khanect.com")
val cloudGoogleWebClientId = providers.gradleProperty("awwal.cloud.googleWebClientId")
    .getOrElse("")
val updateFeedUrl = providers.gradleProperty("awwal.update.feedUrl")
    .getOrElse("https://updates.awwal.khanect.com/v1/android/stable.json")
val mockStreamFallbackOverride = providers.gradleProperty("awwal.allowMockStreamFallback").orNull
fun mockStreamFallbackValue(defaultValue: Boolean): String =
    (mockStreamFallbackOverride?.toBooleanStrictOrNull() ?: defaultValue).toString()

// Local: keystore.properties. CI: env vars written by android-release.yml.
fun envOrProp(envName: String, propName: String): String? =
    System.getenv(envName)?.takeIf { it.isNotBlank() }
        ?: keystoreProperties.getProperty(propName)?.takeIf { it.isNotBlank() }

val releaseStoreFilePath = envOrProp("AWWAL_RELEASE_STORE_FILE", "storeFile")
val releaseStorePassword = envOrProp("AWWAL_RELEASE_STORE_PASSWORD", "storePassword")
val releaseKeyAlias = envOrProp("AWWAL_RELEASE_KEY_ALIAS", "keyAlias")
val releaseKeyPassword = envOrProp("AWWAL_RELEASE_KEY_PASSWORD", "keyPassword")
val releaseStoreFile = releaseStoreFilePath?.let { path ->
    val candidate = file(path)
    if (candidate.isAbsolute) candidate else rootProject.file(path)
}
val hasReleaseSigning = releaseStoreFile != null &&
    releaseStoreFile.isFile &&
    !releaseStorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()
val requireReleaseSigning = providers.gradleProperty("awwal.requireReleaseSigning")
    .getOrElse("false")
    .equals("true", ignoreCase = true)
if (requireReleaseSigning && !hasReleaseSigning) {
    throw GradleException(
        "Release signing is required (awwal.requireReleaseSigning=true) but keystore " +
            "credentials are incomplete. Provide keystore.properties or AWWAL_RELEASE_* env vars."
    )
}

android {
    namespace = "com.universal.messenger"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.universal.messenger"
        minSdk = 26
        targetSdk = 37
        versionCode = 29
        versionName = "1.1.3"
        buildConfigField("String", "AWWAL_GATEWAY_URL", "\"$defaultGatewayUrl\"")
        buildConfigField("String", "AWWAL_GATEWAY_API_KEY", "\"$gatewayApiKey\"")
        buildConfigField("String", "AWWAL_CLOUD_URL", "\"$cloudUrl\"")
        buildConfigField("String", "AWWAL_CLOUD_GOOGLE_WEB_CLIENT_ID", "\"$cloudGoogleWebClientId\"")
        buildConfigField("String", "AWWAL_UPDATE_FEED_URL", "\"$updateFeedUrl\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "AWWAL_ALLOW_MOCK_STREAM_FALLBACK", mockStreamFallbackValue(defaultValue = true))
        }
        release {
            buildConfigField("boolean", "AWWAL_ALLOW_MOCK_STREAM_FALLBACK", mockStreamFallbackValue(defaultValue = false))
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Local convenience may fall back to debug signing; CI must pass
            // -Pawwal.requireReleaseSigning=true so production never ships debug-signed.
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    sourceSets {
        getByName("androidTest") {
            assets.directories.add("$projectDir/schemas")
        }
    }
    packaging {
        jniLibs {
            keepDebugSymbols += setOf(
                "**/libandroidx.graphics.path.so",
                "**/libbarhopper_v3.so",
                "**/libdatastore_shared_counter.so",
                "**/libimage_processing_util_jni.so",
                "**/libsurface_util_jni.so"
            )
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll(
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
            "-opt-in=androidx.compose.animation.ExperimentalAnimationApi"
        )
    }
}

dependencies {
    baselineProfile(project(":benchmark"))

    val composeBomArtifact = "androidx.compose:compose-bom:2026.06.01"
    // Product decision: Awwal uses Material 3 Expressive alpha wrappers while
    // the app shell migrates to the official expressive toolbar APIs.
    val material3ExpressiveVersion = "1.5.0-alpha24"
    val material3AdaptiveNavigationSuiteVersion = material3ExpressiveVersion

    // Platform Core
    implementation("androidx.core:core-ktx:1.19.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.navigation:navigation-compose:2.9.8")
    implementation("androidx.fragment:fragment-ktx:1.8.9")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.datastore:datastore-preferences:1.2.1")
    implementation("androidx.security:security-crypto:1.1.0")
    implementation("androidx.credentials:credentials:1.7.0-alpha02")
    implementation("androidx.credentials:credentials-play-services-auth:1.7.0-alpha02")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.2.0")
    implementation("androidx.camera:camera-camera2:1.6.1")
    implementation("androidx.camera:camera-lifecycle:1.6.1")
    implementation("androidx.camera:camera-view:1.6.1")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")

    // Jetpack Compose 1.8+ (Slate & Monochrome styling engine)
    implementation(platform(composeBomArtifact))
    testImplementation(platform(composeBomArtifact))
    androidTestImplementation(platform(composeBomArtifact))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3:$material3ExpressiveVersion")
    implementation("androidx.compose.material3.adaptive:adaptive:1.2.0")
    implementation("androidx.compose.material3.adaptive:adaptive-layout:1.2.0")
    implementation("androidx.compose.material3.adaptive:adaptive-navigation:1.2.0")
    implementation("androidx.compose.material3:material3-adaptive-navigation-suite:$material3AdaptiveNavigationSuiteVersion")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.animation:animation")

    // Ktor Client 3.0+ (Server-Sent Events streaming client)
    implementation("io.ktor:ktor-client-core:3.5.1")
    implementation("io.ktor:ktor-client-okhttp:3.5.1")
    implementation("io.ktor:ktor-client-content-negotiation:3.5.1")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.5.1")

    // Kotlinx Serialization & Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("androidx.work:work-runtime-ktx:2.11.2")

    // Room Database (SQLite Cache)
    implementation("androidx.room:room-runtime:2.8.4")
    implementation("androidx.room:room-ktx:2.8.4")
    ksp("androidx.room:room-compiler:2.8.4")


    // Coil (Image Loading)
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Debugging / Testing
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("io.ktor:ktor-client-mock:3.5.1")
    testImplementation("androidx.arch.core:core-testing:2.2.0")
    androidTestImplementation("androidx.room:room-testing:2.8.4")
    androidTestImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    androidTestImplementation("androidx.test:core-ktx:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation("androidx.navigation:navigation-testing:2.9.8")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
