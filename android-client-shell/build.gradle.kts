import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.plugin.serialization)
    alias(libs.plugins.ksp)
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
val gatewayPinsProvider = providers.gradleProperty("awwal.gateway.pins")
val gatewayPinExpirationProvider = providers.gradleProperty("awwal.gateway.pinExpiration")

val stagingGatewayUrl = gatewayUrlOverride.ifBlank { "https://staging.awwal.example.com" }
val prodGatewayUrl = gatewayUrlOverride.ifBlank { "https://api.awwal.example.com" }
val stagingGatewayHost = stagingGatewayUrl.removePrefix("https://").removePrefix("http://").trimEnd('/')
val prodGatewayHost = prodGatewayUrl.removePrefix("https://").removePrefix("http://").trimEnd('/')
val letsEncryptBackupPin = "C5+lpZ7tcVwmwQIMcRtPjsQtLWUGXQrzpeacP8+CBkc="

fun resolvedGatewayPins(rawPins: String): List<String> {
    val cleaned = rawPins.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    if (cleaned.isEmpty()) return emptyList()
    return if (cleaned.contains(letsEncryptBackupPin)) cleaned else cleaned + letsEncryptBackupPin
}

fun networkSecurityConfigXml(
    domain: String,
    rawPins: String,
    pinExpiration: String
): String {
    val pins = resolvedGatewayPins(rawPins)
    if (pins.isEmpty()) {
        return """
            <?xml version="1.0" encoding="utf-8"?>
            <network-security-config>
                <base-config cleartextTrafficPermitted="false" />
            </network-security-config>
        """.trimIndent()
    }
    val pinElements = pins.joinToString(separator = "\n            ") { pin ->
        """<pin digest="SHA-256">$pin</pin>"""
    }
    return """
        <?xml version="1.0" encoding="utf-8"?>
        <!-- Pin-set per https://developer.android.com/privacy-and-security/security-config -->
        <network-security-config>
            <base-config cleartextTrafficPermitted="false" />
            <domain-config cleartextTrafficPermitted="false">
                <domain includeSubdomains="true">$domain</domain>
                <pin-set expiration="$pinExpiration">
                    $pinElements
                </pin-set>
                <trust-anchors>
                    <certificates src="system" />
                </trust-anchors>
            </domain-config>
        </network-security-config>
    """.trimIndent()
}

val generateNetworkSecurityConfig by tasks.registering {
    val stagingOutputDir = layout.buildDirectory.dir("generated/networkSecurity/staging/xml")
    val prodOutputDir = layout.buildDirectory.dir("generated/networkSecurity/prod/xml")

    outputs.dir(stagingOutputDir)
    outputs.dir(prodOutputDir)

    doLast {
        val pins = gatewayPinsProvider.orElse("").get()
        val expiration = gatewayPinExpirationProvider.orElse("2027-12-31").get()
        val stagingFile = stagingOutputDir.get().file("network_security_config.xml").asFile
        val prodFile = prodOutputDir.get().file("network_security_config.xml").asFile
        stagingFile.parentFile.mkdirs()
        prodFile.parentFile.mkdirs()
        stagingFile.writeText(networkSecurityConfigXml(stagingGatewayHost, pins, expiration))
        prodFile.writeText(networkSecurityConfigXml(prodGatewayHost, pins, expiration))
    }
}

android {
    namespace = "com.universal.messenger"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.universal.messenger"
        minSdk = 26
        targetSdk = 37
        versionCode = 5
        versionName = "1.0.5"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    flavorDimensions += "environment"
    productFlavors {
        create("dev") {
            dimension = "environment"
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            buildConfigField("String", "AWWAL_GATEWAY_URL", "\"http://10.0.2.2:3000\"")
            buildConfigField("boolean", "AWWAL_ALLOW_MOCK_STREAM_FALLBACK", "true")
            buildConfigField("String", "AWWAL_GATEWAY_API_KEY", "\"\"")
        }
        create("staging") {
            dimension = "environment"
            applicationIdSuffix = ".staging"
            versionNameSuffix = "-staging"
            buildConfigField("String", "AWWAL_GATEWAY_URL", "\"$stagingGatewayUrl\"")
            buildConfigField("boolean", "AWWAL_ALLOW_MOCK_STREAM_FALLBACK", "false")
            buildConfigField("String", "AWWAL_GATEWAY_API_KEY", "\"$gatewayApiKey\"")
        }
        create("prod") {
            dimension = "environment"
            buildConfigField("String", "AWWAL_GATEWAY_URL", "\"$prodGatewayUrl\"")
            buildConfigField("boolean", "AWWAL_ALLOW_MOCK_STREAM_FALLBACK", "false")
            buildConfigField("String", "AWWAL_GATEWAY_API_KEY", "\"$gatewayApiKey\"")
        }
    }

    signingConfigs {
        create("release") {
            if (keystorePropertiesFile.exists()) {
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (keystorePropertiesFile.exists()) {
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
        getByName("staging") {
            res.directories.add(layout.buildDirectory.dir("generated/networkSecurity/staging").get().asFile.path)
        }
        getByName("prod") {
            res.directories.add(layout.buildDirectory.dir("generated/networkSecurity/prod").get().asFile.path)
        }
        getByName("androidTest") {
            assets.directories.add("$projectDir/schemas")
        }
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

tasks.named("preBuild") {
    dependsOn(generateNetworkSecurityConfig)
}

tasks.matching { it.name == "assembleProdRelease" }.configureEach {
    doFirst {
        if (!keystorePropertiesFile.exists()) {
            error(
                "Prod release requires android-client-shell/keystore.properties and a release keystore. " +
                    "Refusing to build a debug-signed production APK."
            )
        }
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
    val material3ExpressivePreview = providers
        .gradleProperty("awwal.material3.expressivePreview")
        .map(String::toBoolean)
        .getOrElse(false)
    val composeBomArtifact = if (material3ExpressivePreview) {
        "androidx.compose:compose-bom-alpha:2026.05.00"
    } else {
        "androidx.compose:compose-bom:2026.05.00"
    }
    val material3Version = if (material3ExpressivePreview) {
        "1.5.0-alpha19"
    } else {
        "1.4.0"
    }

    // Platform Core
    implementation("androidx.core:core-ktx:1.19.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.fragment:fragment-ktx:1.8.9")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.datastore:datastore-preferences:1.2.1")
    implementation("androidx.security:security-crypto:1.1.0")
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
    implementation("androidx.compose.material3:material3:$material3Version")
    implementation("androidx.compose.material3.adaptive:adaptive:1.2.0")
    implementation("androidx.compose.material3.adaptive:adaptive-layout:1.2.0")
    implementation("androidx.compose.material3.adaptive:adaptive-navigation:1.2.0")
    implementation("androidx.compose.material3:material3-adaptive-navigation-suite:1.4.0")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.animation:animation-android")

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
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
