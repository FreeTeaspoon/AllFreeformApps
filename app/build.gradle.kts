plugins {
    id("com.android.application")
}

// Release signing comes from ~/.gradle/gradle.properties (CHROMEKEYBOARDFIX_* keys).
// Falls back to the debug key when they are absent so anyone can build.
val releaseStoreFile = providers.gradleProperty("CHROMEKEYBOARDFIX_STORE_FILE").orNull
val hasReleaseKey = releaseStoreFile != null && file(releaseStoreFile).exists()

android {
    namespace = "dev.freeteaspoon.allfreeformapps"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.freeteaspoon.allfreeformapps"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(releaseStoreFile!!)
                storePassword = providers.gradleProperty("CHROMEKEYBOARDFIX_STORE_PASSWORD").get()
                keyAlias = providers.gradleProperty("CHROMEKEYBOARDFIX_KEY_ALIAS").get()
                keyPassword = providers.gradleProperty("CHROMEKEYBOARDFIX_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (hasReleaseKey) signingConfigs.getByName("release")
                            else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    compileOnly("de.robv.android.xposed:api:82")
}
