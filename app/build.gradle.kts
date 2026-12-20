import java.util.Properties

// PFrame app module (F00 owns this file). No version strings here: see
// gradle/libs.versions.toml. Kotlin comes from AGP's built-in Kotlin support; the compose and
// serialization compiler plugins use the same Kotlin version.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// Release signing comes from ~/.gradle/gradle.properties, never from the repo (F00 section 10):
// pframe.keystore.path, pframe.keystore.password, pframe.key.alias, pframe.key.password
val userGradleProperties = Properties().apply {
    val file = File(System.getProperty("user.home"), ".gradle/gradle.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}
fun signingProp(name: String): String? =
    (findProperty(name) as String?) ?: userGradleProperties.getProperty(name)

// CI sets -Ppframe.testJavaVersion=21 because Robolectric's native runtime crashes under JDK 25
// on Linux. Unset locally: unit tests run on the Gradle JDK.
(findProperty("pframe.testJavaVersion") as String?)?.let {
    val n = it.toIntOrNull()?.takeIf { v -> v > 0 }
        ?: throw GradleException("pframe.testJavaVersion must be a positive integer, got '$it'")
    tasks.withType<Test>().configureEach {
        javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(n)) })
    }
}

android {
    namespace = "dev.maharshpatel.pframe"
    // 37.1 is the lowest that the pinned AndroidX, Compose and OkHttp releases accept, and is
    // installed locally (F00 spec section 1).
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "dev.maharshpatel.pframe"
        minSdk = 29
        // Phones and tablets (2026-12-20). The frame (Android 10) behaves as with 29: what a
        // target changes only applies on the Android versions that know about it.
        targetSdk = 37
        // CI sets these from the release tag: -Ppframe.versionName / -Ppframe.versionCode.
        versionCode = (findProperty("pframe.versionCode") as String?)?.let {
            it.toIntOrNull()?.takeIf { code -> code > 0 }
                ?: throw GradleException("pframe.versionCode must be a positive integer, got '$it'")
        } ?: 1
        versionName = (findProperty("pframe.versionName") as String?) ?: "1.0.0"

        ndk {
            // The frame has a 32-bit userspace only (NFR-2); phones and tablets are 64-bit.
            abiFilters += listOf("armeabi-v7a", "arm64-v8a")
        }
    }

    signingConfigs {
        create("release") {
            val path = signingProp("pframe.keystore.path")
            if (path != null) {
                storeFile = file(path)
                storePassword = signingProp("pframe.keystore.password")
                keyAlias = signingProp("pframe.key.alias")
                keyPassword = signingProp("pframe.key.password")
            }
        }
    }

    buildTypes {
        debug {
            // No applicationIdSuffix: the debug build replaces the same app on the frame.
            isDebuggable = true
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (signingProp("pframe.keystore.path") != null) {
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

    testOptions {
        unitTests {
            // Robolectric needs merged resources and the manifest.
            isIncludeAndroidResources = true
        }
    }

    lint {
        disable += setOf(
            // Versions are pinned on purpose in the version catalog.
            "GradleDependency",
            "AndroidGradlePluginVersion",
            "NewerVersionAvailable",
            // ARM only: the frame (armeabi-v7a), phones and tablets (arm64-v8a); no ChromeOS.
            "ChromeOsAbiSupport",
        )
        abortOnError = true
        warningsAsErrors = false
    }
}

ksp {
    // Room schema export for F03 (exportSchema = true).
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    implementation(libs.okhttp)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.kotlinx.serialization)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.androidx.datastore.preferences)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.work.runtime.ktx)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.turbine)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.work.testing)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
