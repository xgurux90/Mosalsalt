plugins {
    // (Kotlin is built into the Android Gradle Plugin since 9.0: no separate Kotlin Android plugin.)
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

fun env(name: String): String? = System.getenv(name)?.takeIf { it.isNotBlank() }

/** The last number of the release tag this commit carries (v1.0.78 -> 78), for builds outside GitHub Actions (F-Droid). */
fun tagNumber(): Int? = runCatching {
    providers.exec {
        commandLine("git", "describe", "--tags", "--exact-match", "--match", "v*")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim().substringAfterLast('.').toIntOrNull()
}.getOrNull()

// Version: the GitHub Actions run number (releases are tagged v1.0.<run>); elsewhere
// -PappVersionCode=N, or the release tag being built.
val runNumber = (env("GITHUB_RUN_NUMBER") ?: findProperty("appVersionCode")?.toString())?.toIntOrNull() ?: tagNumber() ?: 1
val repoSlug = env("GITHUB_REPOSITORY") ?: "xgurux90/Mosalsalt"

android {
    namespace = "app.mosalsalat"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }   // Compose 1.13 needs 37.1
    }

    defaultConfig {
        applicationId = "app.mosalsalat"
        minSdk = 23   // Android 6+ (Compose 1.10+ and current AndroidX libraries need it)
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        targetSdk = 36
        versionCode = runNumber
        versionName = "1.0.$runNumber"
        buildConfigField("String", "CATALOG_URL",
            "\"https://raw.githubusercontent.com/$repoSlug/catalog/catalog.json\"")
        buildConfigField("String", "REPO_URL", "\"https://github.com/$repoSlug\"")
        // In-app updates from GitHub Releases; builds for F-Droid turn them off (-PselfUpdate=false).
        buildConfigField("boolean", "SELF_UPDATE", (findProperty("selfUpdate")?.toString() ?: "true").toBoolean().toString())
    }

    signingConfigs {
        create("shared") {
            storeFile = file(env("SIGNING_STORE_FILE") ?: "keystore/mosalsalat-shared.jks")
            storePassword = env("SIGNING_STORE_PASSWORD") ?: "mosalsalat"
            keyAlias = env("SIGNING_KEY_ALIAS") ?: "mosalsalat"
            keyPassword = env("SIGNING_KEY_PASSWORD") ?: "mosalsalat"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            // Drops pictures and layouts nothing uses (mostly from libraries).
            isShrinkResources = true
            // F-Droid signs with its own key: -Punsigned=true leaves the APK unsigned.
            signingConfig = if (findProperty("unsigned")?.toString() == "true") null else signingConfigs.getByName("shared")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            signingConfig = signingConfigs.getByName("shared")
        }
        // For measuring (baselineprofile module, "Performance" workflow): exactly the release
        // build (shrunk, optimised, startup profile included), installable next to nothing else.
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("shared")
            matchingFallbacks += listOf("release")
        }
        // For recording the startup profile (baselineprofile module): release code, not shrunk.
        create("profiling") {
            initWith(getByName("release"))
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("shared")
            matchingFallbacks += listOf("release")
        }
    }

    // Only the app's two languages: the libraries' translations into ~80 others are left out.
    androidResources {
        localeFilters += listOf("ar", "en")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        // Lint runs as a separate report step in CI instead of blocking release builds.
        checkReleaseBuilds = false
        abortOnError = false
        // This lifecycle detector crashes with this lint version and stops the whole run.
        disable += "NullSafeMutableLiveData"
        // The TV banner exists only at xhdpi, the density Android TV uses.
        disable += "IconMissingDensityFolder"
        // targetSdk 36 on purpose (the app is tested against it); Lint knows newer ones.
        disable += "OldTargetApi"
        textReport = true
        textOutput = file("build/reports/lint-results-release.txt")
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

composeCompiler {
    stabilityConfigurationFiles.add(project.layout.projectDirectory.file("compose-stability.conf"))
}

dependencies {
    implementation(project(":core"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.work.runtime)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.okhttp)
    implementation(libs.okhttp.tls)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.youtube.player)
    implementation(libs.androidx.palette)
    implementation(libs.androidx.glance)
    implementation(libs.zxing.core)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.tvprovider)
    implementation(libs.androidx.profileinstaller)

    testImplementation(libs.junit)

    // Smoke tests on an emulator (CI "UI tests" workflow): the app starts and the main
    // screens open on a phone and on Android TV without crashing.
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.uiautomator)
    debugImplementation(libs.compose.ui.test.manifest)
    // Memory leaks: the debug build watches destroyed screens; LeakTest fails if one is kept.
    debugImplementation(libs.leakcanary.android)
    androidTestImplementation(libs.leakcanary.instrumentation)
}
