plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// CI passes the Actions run number; every build is a higher versionCode.
val buildNumber = (project.findProperty("buildNumber") as String?)?.toIntOrNull() ?: 1

/** Google Play package ID. Permanent after the first upload; set from the studio name. */
val playApplicationId = "com.consolelauncher.app"

android {
    namespace = "dev.console.launcher"
    // Compiled against Android 17.1 (the newer AndroidX needs it); the app still targets 36.
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        minSdk = 29
        targetSdk = 36
        versionCode = buildNumber
        // On-device journeys (app/src/androidTest), run by the device-test workflow on an emulator.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // The owner's keys are never in this repository: CI reads them from the Actions secrets
        // (ci/signing.sh), and the owner keeps the files. Without them (a build elsewhere),
        // Android's debug key signs, and such a build cannot update an installed Console.
        // Fixed personal key, so every build installs over the last without wiping the layout.
        System.getenv("CONSOLE_KEYSTORE_FILE")?.let { path ->
            create("console") {
                storeFile = file(path)
                storePassword = System.getenv("CONSOLE_KEY_PASSWORD")
                keyAlias = "console"
                keyPassword = System.getenv("CONSOLE_KEY_PASSWORD")
            }
        }
        // Google Play upload key. Play re-signs with its own app signing key; if this one is
        // ever lost, Play Console can reset it.
        System.getenv("CONSOLE_UPLOAD_FILE")?.let { path ->
            create("upload") {
                storeFile = file(path)
                storePassword = System.getenv("CONSOLE_UPLOAD_PASSWORD")
                keyAlias = "upload"
                keyPassword = System.getenv("CONSOLE_UPLOAD_PASSWORD")
            }
        }
    }

    flavorDimensions += "dist"
    productFlavors {
        // The owner's own phone build: sideloaded APK from GitHub Releases.
        create("personal") {
            dimension = "dist"
            applicationId = "dev.console.launcher"
            versionName = "0.1.$buildNumber"
            signingConfig = signingConfigs.findByName("console") ?: signingConfigs.getByName("debug")
        }
        // Google Play build: an app bundle (.aab) for the Play Console.
        create("play") {
            dimension = "dist"
            applicationId = playApplicationId
            versionName = "1.0.$buildNumber"
            signingConfig = signingConfigs.findByName("upload") ?: signingConfigs.getByName("debug")
        }
    }

    // Console picks its own language (and the prayer widget's) whatever the phone's is, so a
    // Play install keeps both languages rather than only the phone's.
    bundle {
        language {
            enableSplit = false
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
            // Signing comes from the flavor (personal or play).
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
    lint {
        // Lint errors block the release (warnings are reported in the "Lint summary" notice
        // but don't). There are none today; keep it that way.
        abortOnError = true
        warningsAsErrors = false
        checkDependencies = false
    }
    testOptions {
        // JVM unit tests: framework stubs return defaults instead of throwing (e.g. Log.w).
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    // Writes the startup profile (src/main/baseline-prof.txt, plus the ones Compose ships) on
    // the phone at first launch, so a sideloaded APK opens as fast as a Play install.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")

    // Test-only (never packaged in the APK): JVM unit tests run in CI.
    testImplementation("junit:junit:4.13.2")
    // Real org.json for layout-file tests; the Android stub has no behaviour on the JVM.
    testImplementation("org.json:json:20261213")
    // Android on the JVM for tests that need a real Context (saved layout, recovery).
    testImplementation("org.robolectric:robolectric:4.18.1")

    // Test-only: on-device journeys (androidTest APK; never inside console.apk). The manifest
    // stub is debug-only and lets the Compose test rule start an empty activity.
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:rules:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.4.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
