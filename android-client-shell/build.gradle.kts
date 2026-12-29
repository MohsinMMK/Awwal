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
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.universal.messenger"
        minSdk = 26
        targetSdk = 37
        versionCode = 36
        versionName = "1.2.2"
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
        }
        release {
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
        // Robolectric screenshot smoke tests render real Compose screens on the JVM.
        unitTests.isIncludeAndroidResources = true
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

    // Platform
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.security.crypto)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.mlkit.barcode.scanning)
    implementation(libs.androidx.work.runtime.ktx)
    // T4-F3 home-screen widget (Jetpack Glance).
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)

    // Jetpack Compose: versions come from the BOM; Material 3 Expressive is pinned in the catalog.
    implementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.navigation.suite)
    implementation(libs.androidx.compose.material3.adaptive)
    implementation(libs.androidx.compose.material3.adaptive.layout)
    implementation(libs.androidx.compose.material3.adaptive.navigation)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    // Networking (Ktor SSE client), serialization, coroutines
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    // Room (SQLite cache)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Tests
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.androidx.navigation.testing)
    testImplementation(libs.androidx.glance.appwidget.testing)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.core.ktx)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.navigation.testing)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}

// Robolectric (https://robolectric.org/) on JDK 17+: open the JDK internals its FileDescriptor
// interceptor uses. `-Pawwal.robolectricDependencyDir=<dir>` runs it offline against a
// pre-downloaded android-all jar (for sandboxes that cannot reach Maven Central at test time).
tasks.withType<Test>().configureEach {
    jvmArgs(
        "--add-exports=java.base/jdk.internal.access=ALL-UNNAMED",
        "--add-opens=java.base/jdk.internal.access=ALL-UNNAMED",
        "--add-opens=java.base/java.io=ALL-UNNAMED"
    )
    providers.gradleProperty("awwal.robolectricDependencyDir").orNull?.let { dir ->
        systemProperty("robolectric.offline", "true")
        systemProperty("robolectric.dependency.dir", dir)
    }
    systemProperty(
        "awwal.renderDir",
        layout.buildDirectory.dir("outputs/renders").get().asFile.absolutePath
    )
}
