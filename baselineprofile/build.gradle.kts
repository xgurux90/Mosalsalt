plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.kotlin.android)
}

/**
 * Records the app's startup profile: drives the app like a viewer (start, scroll Home,
 * open the other tabs) on an emulator and writes which code runs. The "Startup profile"
 * workflow copies the result to app/src/main/baseline-prof.txt, which Android uses to
 * compile that code ahead of time when the app is installed (faster first start).
 */
android {
    namespace = "app.mosalsalat.baselineprofile"
    compileSdk = 36

    defaultConfig {
        minSdk = 23
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // CI measures on emulators: numbers are for comparing runs, not absolute.
        testInstrumentationRunnerArguments["androidx.benchmark.suppressErrors"] = "EMULATOR,LOW-BATTERY"
    }

    // Runs against the app's "profiling" build: release code, not shrunk, so the profile
    // has the real class names (R8 renames them when the release build uses the profile).
    buildTypes {
        create("profiling") {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
        // Measures the release build (AppBenchmarks): start-up time and frame times.
        create("benchmark") {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }

    targetProjectPath = ":app"
    experimentalProperties["android.experimental.self-instrumenting"] = true

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

androidComponents {
    beforeVariants(selector().all()) { it.enable = it.buildType == "profiling" || it.buildType == "benchmark" }
}

dependencies {
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}
