import java.util.Properties

val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// Debug builds carry build metadata from git after a "+" (#114), e.g.
// 0.2.27+dev.18.693cf30: commits since the last tag and the short commit, plus
// ".dirty" with local changes. AppVersion ignores the "+" part, so the in-app
// updater still compares against the release version. Release builds are untouched.
fun debugVersionSuffix(): String {
    val described = runCatching {
        providers.exec {
            commandLine("git", "describe", "--tags", "--long", "--always", "--dirty")
            isIgnoreExitValue = true
        }.standardOutput.asText.get().trim()
    }.getOrDefault("")
    val m = Regex("""^.*-(\d+)-g([0-9a-f]+)(-dirty)?$""").find(described)
    return when {
        m != null -> "+dev.${m.groupValues[1]}.${m.groupValues[2]}" + if (m.groupValues[3].isNotEmpty()) ".dirty" else ""
        described.matches(Regex("[0-9a-f]{7,}(-dirty)?")) -> "+dev.${described.replace("-dirty", ".dirty")}"
        else -> "+dev"
    }
}

android {
    namespace = "app.ocphotos"
    compileSdk = 37

    if (keystoreProps.isNotEmpty()) {
        signingConfigs {
            create("release") {
                storeFile = file(keystoreProps["storeFile"] as String)
                storePassword = keystoreProps["storePassword"] as String
                keyAlias = keystoreProps["keyAlias"] as String
                keyPassword = keystoreProps["keyPassword"] as String
            }
        }
    }

    defaultConfig {
        applicationId = "app.ocphotos"
        minSdk = 29
        targetSdk = 37
        versionCode = 25
        versionName = "0.2.27"
    }

    buildTypes {
        debug {
            versionNameSuffix = debugVersionSuffix()
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (keystoreProps.isNotEmpty()) {
                signingConfig = signingConfigs.getByName("release")
            }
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

    // AGP otherwise puts the dependency list in the APK signing block, encrypted with a
    // Google Play key. Only Play can read it, and F-Droid's scanner refuses a signed APK
    // that carries it, which would rule out reproducible builds with our signature.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.retrofit.core)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp.core)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    implementation(libs.osmdroid.android)

    implementation(libs.androidx.security.crypto)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit:2.4.21")
    testImplementation(libs.kotlinx.coroutines.test)
}
