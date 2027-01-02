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

// versionCode is derived from the version name for every build type (#116), so the stable
// channel and the dev channel of the same package order correctly:
//     code(X.Y.Z, n) = ((X * 100 + Y) * 1000 + Z) * 1000 + n
// with n = 999 for the stable X.Y.Z and n = 1..998 for its dev builds X.Y.Z-dev.n. A stable
// release therefore replaces every dev build of its version (0.2.28-dev.3 = 2028003 <
// 0.2.28 = 2028999 < 0.2.29-dev.1 = 2029001). The app computes the same formula in
// AppVersion.code() to compare builds; keep both in step.
val stableBuild = 999

fun versionCodeOf(version: String, n: Int): Int {
    val parts = version.split('.').map {
        it.toIntOrNull() ?: throw GradleException("versionName $version is not X.Y.Z")
    }
    if (parts.size != 3) throw GradleException("versionName $version is not X.Y.Z")
    val (x, y, z) = parts
    if (x < 0 || y !in 0..99 || z !in 0..999) {
        throw GradleException("versionName $version is out of range: Y must be < 100 and Z < 1000")
    }
    if (n !in 1..stableBuild) throw GradleException("build number $n of $version is not in 1..$stableBuild")
    val code = ((x * 100L + y) * 1000 + z) * 1000 + n
    if (code > 2_100_000_000L) throw GradleException("versionCode $code of $version exceeds Android's limit")
    return code.toInt()
}

/** The version after a release: the patch number plus one (0.2.27 -> 0.2.28). */
fun nextVersion(version: String): String {
    val parts = version.split('.')
    val patch = parts.last().toIntOrNull() ?: throw GradleException("versionName $version is not X.Y.Z")
    return (parts.dropLast(1) + (patch + 1).toString()).joinToString(".")
}

/**
 * The dev build number n, from -PdevBuild=n. Only asked for when a dev task runs, so other builds
 * do not need it.
 */
val devBuildNumber: Int? = (findProperty("devBuild") as String?)?.toIntOrNull()
val devTaskRequested = gradle.startParameter.taskNames.any { it.contains("Dev", ignoreCase = false) }
if (devTaskRequested && devBuildNumber == null) {
    throw GradleException(
        "The dev build needs its build number: ./gradlew :app:assembleDev -PdevBuild=N " +
            "(scripts/publish-dev.sh computes N from the F-Droid repository)",
    )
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
        // The last release; the dev builds are named after the next one.
        versionName = "0.2.29"
        versionCode = versionCodeOf(versionName!!, stableBuild)
        buildConfigField("String", "UPDATE_CHANNEL_DEFAULT", "\"stable\"")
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
        // The dev channel (#116): the same app (same applicationId, same release key), built as
        // a release (R8 included) and named after the next version, 0.2.27 -> 0.2.28-dev.N.
        // Published to the F-Droid repository by scripts/publish-dev.sh.
        create("dev") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
            buildConfigField("String", "UPDATE_CHANNEL_DEFAULT", "\"dev\"")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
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

androidComponents {
    onVariants(selector().withBuildType("dev")) { variant ->
        val next = nextVersion(android.defaultConfig.versionName!!)
        val n = devBuildNumber ?: 1
        if (n !in 1 until stableBuild) throw GradleException("-PdevBuild=$n is not in 1..${stableBuild - 1}")
        variant.outputs.forEach {
            it.versionName.set("$next-dev.$n")
            it.versionCode.set(versionCodeOf(next, n))
        }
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
    testImplementation("org.robolectric:robolectric:4.17")
}
