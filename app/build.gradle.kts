plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.example.familyprotect"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.familyprotect"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val releaseKeystorePath = (project.findProperty("FP_KEYSTORE_PATH") as String? ?: System.getenv("FP_KEYSTORE_PATH"))
        ?.trim()?.takeIf { it.isNotEmpty() }
    val releaseStorePass = (project.findProperty("FP_KEYSTORE_PASSWORD") as String? ?: System.getenv("FP_KEYSTORE_PASSWORD"))
        ?.trim()?.takeIf { it.isNotEmpty() }
    val releaseKeyAlias = (project.findProperty("FP_KEY_ALIAS") as String? ?: System.getenv("FP_KEY_ALIAS"))
        ?.trim()?.takeIf { it.isNotEmpty() }
    val releaseKeyPass = (project.findProperty("FP_KEY_PASSWORD") as String? ?: System.getenv("FP_KEY_PASSWORD"))
        ?.trim()?.takeIf { it.isNotEmpty() }

    if (releaseKeystorePath != null && releaseStorePass != null && releaseKeyAlias != null && releaseKeyPass != null) {
        signingConfigs {
            create("release") {
                storeFile = file(releaseKeystorePath)
                storePassword = releaseStorePass
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPass
            }
        }
    }

    fun String.escapeBuildConfig(): String = replace("\\", "\\\\").replace("\"", "\\\"")

    val debugBackendUrl = (project.findProperty("backendUrl") as String?)
        ?.trim()?.takeIf { it.isNotEmpty() }
        ?: "http://10.0.2.2:8000"
    val stagingBackendUrl = (project.findProperty("stagingBackendUrl") as String?)
        ?.trim()?.takeIf { it.isNotEmpty() }
        ?: "https://staging.familyprotect.invalid"
    val releaseBackendUrl = (project.findProperty("releaseBackendUrl") as String?)
        ?.trim()?.takeIf { it.isNotEmpty() }
        ?: "https://api.familyprotect.invalid"

    if (releaseBackendUrl.startsWith("http://", ignoreCase = true)) {
        throw GradleException("Release BACKEND_URL must use HTTPS, got: $releaseBackendUrl")
    }

    buildTypes {
        debug {
            buildConfigField("String", "BACKEND_URL", "\"${debugBackendUrl.escapeBuildConfig()}\"")
            buildConfigField("boolean", "ALLOW_SIMULATED_OTP", "true")
            buildConfigField("boolean", "ALLOW_DEMO_MODE", "true")
            manifestPlaceholders["usesCleartextTraffic"] = "true"
        }
        create("staging") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".staging"
            matchingFallbacks += listOf("debug")
            buildConfigField("String", "BACKEND_URL", "\"${stagingBackendUrl.escapeBuildConfig()}\"")
            buildConfigField("boolean", "ALLOW_SIMULATED_OTP", "false")
            buildConfigField("boolean", "ALLOW_DEMO_MODE", "true")
            manifestPlaceholders["usesCleartextTraffic"] = "false"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            buildConfigField("String", "BACKEND_URL", "\"${releaseBackendUrl.escapeBuildConfig()}\"")
            buildConfigField("boolean", "ALLOW_SIMULATED_OTP", "false")
            buildConfigField("boolean", "ALLOW_DEMO_MODE", "false")
            manifestPlaceholders["usesCleartextTraffic"] = "false"
            // Shrink and optimize with R8. Keep rule in proguard-rules.pro preserves RoomDatabase_Impl.<init>().
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.barcode.scanning)
    implementation(libs.play.services.code.scanner)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}