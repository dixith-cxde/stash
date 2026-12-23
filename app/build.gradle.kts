import java.net.URI
import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// On-device speech-to-text (voice notes): sherpa-onnx with ONNX Runtime linked in. The AAR is a
// GitHub release asset, not on Maven, so it's fetched once into app/libs (git-ignored) and
// checked against a pinned SHA-256 before use.
val sherpaVersion = "2.0.4"
val sherpaSha256 = "0a8a733aeec4da28f0a22375606ee1c7d8b9c7125babd707a9a0d4e3a3975087"
val sherpaAar: File = file("libs/sherpa-onnx-static-link-onnxruntime-$sherpaVersion.aar")
fun sha256Of(f: File): String = MessageDigest.getInstance("SHA-256")
    .digest(f.readBytes()).joinToString("") { "%02x".format(it) }
if (!sherpaAar.exists() || sha256Of(sherpaAar) != sherpaSha256) {
    sherpaAar.parentFile.mkdirs()
    val url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/v$sherpaVersion/sherpa-onnx-static-link-onnxruntime-$sherpaVersion.aar"
    val tmp = File(sherpaAar.path + ".part")
    URI(url).toURL().openStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
    check(sha256Of(tmp) == sherpaSha256) { "sherpa-onnx AAR checksum mismatch" }
    tmp.renameTo(sherpaAar)
}

android {
    namespace = "app.stash.bookmarks"
    // Compose 1.13 / material3 1.5 need the 37.1+ SDK to compile against (AAR metadata check).
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "app.stash.bookmarks"
        minSdk = 26
        targetSdk = 36
        // CI passes the release version (scripts/release-version.js: next tag, code = M*1e6+m*1e3+p).
        versionCode = (findProperty("stashVersionCode") as String?)?.toInt() ?: 17
        versionName = (findProperty("stashVersionName") as String?) ?: "1.3.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Phones only: the speech engine's native code is ~26 MB per ABI.
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    // The Stash release key, from Gradle properties (CI: ORG_GRADLE_PROJECT_STASH_UPLOAD_*).
    // Without them a local release build is left unsigned rather than signed with another key.
    val uploadStore = findProperty("STASH_UPLOAD_STORE_FILE") as String?
    val releaseSigning = uploadStore?.let { store ->
        signingConfigs.create("release") {
            storeFile = file(store)
            storePassword = findProperty("STASH_UPLOAD_STORE_PASSWORD") as String?
            keyAlias = findProperty("STASH_UPLOAD_KEY_ALIAS") as String?
            keyPassword = findProperty("STASH_UPLOAD_KEY_PASSWORD") as String?
        }
    }

    // Debug builds use this checked-in key (Android's standard debug credentials, not a secret),
    // so each CI debug build updates the one on the phone instead of needing an uninstall.
    signingConfigs.getByName("debug") {
        storeFile = file("debug.keystore")
        storePassword = "android"
        keyAlias = "androiddebugkey"
        keyPassword = "android"
    }

    buildTypes {
        // Debug installs beside the release app (its own id and data), for phone tests.
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            signingConfig = releaseSigning
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    constraints {
        implementation("org.jetbrains.kotlin:kotlin-stdlib-jdk7:2.2.10")
        implementation("org.jetbrains.kotlin:kotlin-stdlib-jdk8:2.2.10")
    }
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.appcompat)
    implementation(libs.google.material)
    implementation(libs.androidx.activity.compose)

    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.graphics.shapes)

    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.sqlite)
    implementation(libs.androidx.sqlite.framework)
    implementation(libs.requery.sqlite)
    implementation(files(sherpaAar))
    implementation(libs.commons.compress)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.webkit)

    implementation(libs.glide)
    implementation(libs.glide.okhttp3)
    implementation(libs.glide.avif)
    implementation(libs.okhttp)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockito.core)
    testImplementation(libs.org.json)
}
