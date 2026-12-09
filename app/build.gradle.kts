import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

// Release signing credentials live in local.properties (git-ignored); the
// keystore itself lives in /secret (git-ignored). Never commit either.
val keystoreProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

// Keep live ad identifiers out of source control. Debug builds always use
// official Google test IDs; release builds read production values from local.properties.
val testAdmobAppId = "ca-app-pub-3940256099942544~3347511713"
val testAdmobBannerAdUnitId = "ca-app-pub-3940256099942544/6300978111"
val testAdmobInterstitialAdUnitId = "ca-app-pub-3940256099942544/1033173712"
val admobAppId = keystoreProps.getProperty("admob.app.id") ?: testAdmobAppId
val admobBannerAdUnitId = keystoreProps.getProperty("admob.banner.ad.unit") ?: testAdmobBannerAdUnitId
val admobInterstitialAdUnitId = keystoreProps.getProperty("admob.interstitial.ad.unit") ?: testAdmobInterstitialAdUnitId

android {
    namespace = "com.rkdevstudios.craggygames"
    compileSdk {
        version = release(37) {
            minorApiLevel = 0
        }
    }

    defaultConfig {
        applicationId = "com.rkdevstudios.craggygames"
        minSdk = 24
        targetSdk = 36
        versionCode = 3
        versionName = "2.0.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            val storeFile = keystoreProps["RELEASE_STORE_FILE"] as? String
            if (storeFile != null) {
                this.storeFile = rootProject.file(storeFile)
                this.storePassword = keystoreProps["RELEASE_STORE_PASSWORD"] as String
                this.keyAlias = keystoreProps["RELEASE_KEY_ALIAS"] as String
                this.keyPassword = keystoreProps["RELEASE_KEY_PASSWORD"] as String
            }
        }
    }

    buildTypes {
        debug {
            manifestPlaceholders["admobAppId"] = testAdmobAppId
            buildConfigField("String", "ADMOB_BANNER_AD_UNIT_ID", "\"$testAdmobBannerAdUnitId\"")
            buildConfigField("String", "ADMOB_INTERSTITIAL_AD_UNIT_ID", "\"$testAdmobInterstitialAdUnitId\"")
        }
        release {
            manifestPlaceholders["admobAppId"] = admobAppId
            buildConfigField("String", "ADMOB_BANNER_AD_UNIT_ID", "\"$admobBannerAdUnitId\"")
            buildConfigField("String", "ADMOB_INTERSTITIAL_AD_UNIT_ID", "\"$admobInterstitialAdUnitId\"")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (keystoreProps["RELEASE_STORE_FILE"] != null) {
                signingConfig = signingConfigs.getByName("release")
            } else {
                println("WARNING: no signing credentials in local.properties - release build will be UNSIGNED")
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    // Compose via the BOM
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    // Image loading for game thumbnails
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    // Ads: Google Mobile Ads SDK (AdMob) + UMP consent (Phase B)
    implementation(libs.gms.play.services.ads)
    implementation(libs.gms.user.messaging.platform)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
