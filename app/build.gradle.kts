import java.util.Properties
import java.io.FileInputStream

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val versionProps = Properties().apply {
    load(FileInputStream(rootProject.file("version.properties")))
}

android {
    namespace = "com.jefz.jefzvpn"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.jefz.jefzvpn"
        minSdk = 24
        targetSdk = 34
        versionCode = versionProps.getProperty("versionCode").toInt()
        versionName = versionProps.getProperty("versionName")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Binary core (xray-core/hev-socks5-tunnel) untuk sekarang hanya dibuild untuk arm64-v8a
        // (lihat scripts/build_core.sh). Batasi APK ke arch ini supaya tidak terpasang
        // di device yang tidak punya binary core-nya (akan gagal connect kalau dipaksa).
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    // Signing diambil dari env var yang disuplai GitHub Actions (lihat .github/workflows/build.yml).
    // Keystore yang SAMA dipakai di setiap release -> update bisa dipasang tanpa uninstall.
    signingConfigs {
        create("release") {
            val ksPath = System.getenv("JEFZVPN_KEYSTORE_PATH")
            if (ksPath != null) {
                storeFile = file(ksPath)
                storePassword = System.getenv("JEFZVPN_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("JEFZVPN_KEY_ALIAS")
                keyPassword = System.getenv("JEFZVPN_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (System.getenv("JEFZVPN_KEYSTORE_PATH") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        viewBinding = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.activity:activity-compose:1.9.1")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.7.7")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Scan QR config (vmess://, vless://, trojan://, ss://)
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")

    // Parsing JSON config Xray
    implementation("com.google.code.gson:gson:2.11.0")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
