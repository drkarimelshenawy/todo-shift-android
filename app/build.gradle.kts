import java.util.Properties

plugins {
    id("com.google.gms.google-services")
    id("com.google.firebase.crashlytics")
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val licenseKey = Properties().apply { rootProject.file("licensing-public-key.properties").inputStream().use { load(it) } }
val licensingKid = requireNotNull(licenseKey.getProperty("kid")).trim()
val licensingSpki = requireNotNull(licenseKey.getProperty("spki")).trim()
require(licensingKid.matches(Regex("[A-Za-z0-9_-]{1,64}")) && licensingSpki.matches(Regex("[A-Za-z0-9_-]{1,2048}")))

android {
    if (providers.gradleProperty("EXMORE_RELEASE_TEST").orNull == "true") testBuildType = "release"
    namespace = "com.exmore.app"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.exmore.app"
        minSdk = 26
        targetSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 103
        versionName = "4.4.7"
        buildConfigField("String", "LICENSING_KID", "\"$licensingKid\"")
        buildConfigField("String", "LICENSING_SPKI", "\"$licensingSpki\"")
        // Preview remains opt-in until independent security and restore acceptance.
        buildConfigField("boolean", "VAULT_PREVIEW_ENABLED", providers.gradleProperty("EXMORE_VAULT_PREVIEW").orElse("false").map { (it == "true").toString() }.get())
        val googleClient = providers.gradleProperty("EXMORE_GOOGLE_WEB_CLIENT_ID").orElse("").get()
        require(googleClient.isEmpty() || googleClient.matches(Regex("[A-Za-z0-9_-]+\\.apps\\.googleusercontent\\.com")))
        buildConfigField("boolean", "REGISTERED_ACCOUNTS_ENABLED", providers.gradleProperty("EXMORE_REGISTERED_ACCOUNTS_ENABLED").orElse("false").map { (it == "true").toString() }.get())
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"$googleClient\"")
        // Keep this release identity synchronized with tools/PREMIUM_CANDIDATE.json.
    }


    signingConfigs {
        create("persistentDebug") {
            val keyPath = System.getenv("EXMORE_SIGNING_FILE")
            val signingPassword = System.getenv("EXMORE_SIGNING_PASSWORD")

            if (!keyPath.isNullOrBlank() &&
                !signingPassword.isNullOrBlank()) {
                storeFile = file(keyPath)
                storePassword = signingPassword
                keyAlias = System.getenv("EXMORE_SIGNING_ALIAS") ?: "exmore"
                keyPassword = signingPassword
            }
        }
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("persistentDebug")
            isDebuggable = false
        }
        getByName("debug") {
            signingConfig = signingConfigs.getByName("persistentDebug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions { unitTests.isIncludeAndroidResources = true }

    buildFeatures {
        buildConfig = true
        compose = true
    }
}

dependencies {
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    // AuthorizationClient.revokeAccess was introduced in 21.4.0 (Google release notes, 2025-07-23).
    implementation("com.google.android.gms:play-services-auth:21.4.0")
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-analytics")
    implementation("com.google.firebase:firebase-messaging")
    implementation("com.google.firebase:firebase-crashlytics")
    implementation("com.google.firebase:firebase-perf")
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-appcheck-playintegrity")
    implementation("com.google.android.play:integrity:1.6.0")
    implementation(project(":cashbook-feature"))
    implementation(project(":cashbook-core"))
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("org.json:json:20240303")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.exifinterface:exifinterface:1.4.1")
    implementation("androidx.compose.material:material-icons-extended")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
}



