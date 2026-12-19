import java.io.File
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Version lives in version.properties at the repo root, so the release number is a
// deliberate edit. -PguardVersionCode / -PguardVersionName still override it.
val versionProps = Properties().apply {
    val file = rootProject.file("version.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val guardVersionCode = (project.findProperty("guardVersionCode") as String?)?.toInt()
    ?: versionProps.getProperty("versionCode", "1").toInt()
val guardVersionName = (project.findProperty("guardVersionName") as String?)
    ?: versionProps.getProperty("versionName", "1.0")

// The signing key never lives in the repo. CI writes it from repository secrets
// and points GUARD_KEYSTORE_PROPS at the properties file it created; a local build
// may use keystore/keystore.properties, which is git-ignored.
val keystoreProps = Properties().apply {
    val envPath = System.getenv("GUARD_KEYSTORE_PROPS")
    val file = if (envPath != null) File(envPath) else rootProject.file("keystore/keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val signingStore: java.io.File? = keystoreProps.getProperty("storeFile")?.let {
    val f = File(it)
    if (f.isAbsolute) f else rootProject.file(it)
}

android {
    namespace = "com.ahmed.guard"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ahmed.guard"
        minSdk = 29
        targetSdk = 35
        versionCode = guardVersionCode
        versionName = guardVersionName
        // Only his phone's ABI: the forwarder is native, and a second ABI would double
        // the download for a device that does not exist.
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    // hev-socks5-tunnel (MIT) is vendored in src/main/cpp/hev and built with the NDK.
    // It carries the packets for the full tunnel; Guard keeps answering DNS itself.
    ndkVersion = "27.0.12077973"
    externalNativeBuild {
        ndkBuild {
            path = file("src/main/cpp/hev/Android.mk")
        }
    }

    signingConfigs {
        if (signingStore != null && signingStore.exists()) {
            create("release") {
                storeFile = signingStore
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (signingStore != null && signingStore.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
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
    }

    // Lint is not part of this pipeline and it pulls extra artifacts on every
    // release build, which fails when the Maven mirror rate-limits the runner.
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    testImplementation("junit:junit:4.13.2")
}
