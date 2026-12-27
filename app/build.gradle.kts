plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Where the app looks for updates. Override with -PupdateUrl=… to test against a local server.
val updateUrl = providers.gradleProperty("updateUrl")
    .getOrElse("https://github.com/Isco23-coder/realtime-translator/releases/latest/download/")

// The release key. Without it, release builds are signed with this computer's debug key.
val releaseKey = providers.environmentVariable("SIGNING_KEYSTORE").orNull

android {
    namespace = "app.taptranslate"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.taptranslate"
        minSdk = 26
        targetSdk = 36
        // Raise both for every release. Phones update when versionCode goes up.
        versionCode = providers.gradleProperty("versionCode").getOrElse("2").toInt()
        versionName = providers.gradleProperty("versionName").getOrElse("0.2.0")
        buildConfigField("String", "UPDATE_URL", "\"$updateUrl\"")
        manifestPlaceholders["cleartext"] = updateUrl.startsWith("http:")
    }

    // One small APK per processor type. Nearly all current phones are arm64-v8a.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    signingConfigs {
        if (releaseKey != null) create("release") {
            storeFile = file(releaseKey)
            storeType = "pkcs12"
            // The key file itself is the secret, so its password adds nothing.
            storePassword = "taptranslate"
            keyAlias = "taptranslate"
            keyPassword = "taptranslate"
        }
    }

    buildFeatures { buildConfig = true }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    // On-device translation. The Thai model is downloaded on demand, not bundled.
    implementation("com.google.mlkit:translate:17.0.3")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
}
