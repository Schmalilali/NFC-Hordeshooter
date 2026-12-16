plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Versioning scheme: MAJOR.MINOR.PATCH-alpha
// - MAJOR: 0 while in alpha (1+ indicates full release)
// - MINOR: increment for major version/feature changes
// - PATCH: increment for gameplay changes and fixes
val appVersionMajor = 0
val appVersionMinor = 3
val appVersionPatch = 0
val appVersionSuffix = "-alpha"
val appVersionName = "$appVersionMajor.$appVersionMinor.$appVersionPatch$appVersionSuffix"
val appVersionCode = appVersionMajor * 10_000 + appVersionMinor * 100 + appVersionPatch

base {
    archivesName.set("NFC-Hordeshooter-$appVersionName")
}

android {
    namespace = "com.example.nfc_hordeshooter"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.nfc_hordeshooter"
        minSdk = 24
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("boolean", "ALLOW_DEMO_CHARACTER_PICKER", "false")
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
        create("demo") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".demo"
            matchingFallbacks += listOf("debug")
            buildConfigField("boolean", "ALLOW_DEMO_CHARACTER_PICKER", "true")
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
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
