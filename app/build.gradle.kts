plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Where the app looks for updates. Override with -PupdateUrl=… to test against a local server.
val updateUrl = providers.gradleProperty("updateUrl")
    .getOrElse("https://github.com/Isco23-coder/realtime-translator/releases/latest/download/")

val geminiUrl = providers.gradleProperty("geminiUrl")
    .getOrElse("https://generativelanguage.googleapis.com/v1beta/")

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
        versionCode = providers.gradleProperty("versionCode").getOrElse("4").toInt()
        versionName = providers.gradleProperty("versionName").getOrElse("0.3.1")
        buildConfigField("String", "UPDATE_URL", "\"$updateUrl\"")
        buildConfigField("String", "GEMINI_URL", "\"$geminiUrl\"")
        manifestPlaceholders["cleartext"] = "http:" in updateUrl + geminiUrl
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
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
}
