plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.grit.app.nativepreview"
    compileSdk = 36
    buildToolsVersion = "35.0.0"

    defaultConfig {
        // Deliberately distinct from the working app (com.grit.app): installing the
        // preview can never replace or erase the installed Astra/GRIT app or its data.
        applicationId = "com.grit.app.nativepreview"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "2.0-phase5"
    }

    buildTypes {
        debug { isMinifyEnabled = false }
        release {
            // Optimized build: R8 full mode (AGP 8 default), resource shrinking, baseline profile.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Preview package only: signed with the debug key so the optimized build is installable for testing.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { abortOnError = true; checkReleaseBuilds = false }
    testOptions { unitTests {
        isIncludeAndroidResources = true
        // Robolectric keeps a download lock in user.home; allow redirecting it when HOME is read-only.
        all { t -> System.getenv("ROBOLECTRIC_HOME")?.let { t.systemProperty("user.home", it) }; t.jvmArgs("-XX:+EnableDynamicAgentLoading") }
    } }
}

kotlin { jvmToolchain(17) }
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
// ./gradlew -PcomposeReports :app:assembleRelease → app/build/compose_compiler (stability / skippability).
if (project.hasProperty("composeReports")) composeCompiler {
    reportsDestination = layout.buildDirectory.dir("compose_compiler")
    metricsDestination = layout.buildDirectory.dir("compose_compiler")
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.03.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")   // installs the baseline profile on non-Play installs
    // Persistent storage: Room for the-architect stores, DataStore for settings and local preferences.
    implementation("androidx.room:room-runtime:2.8.4")
    implementation("androidx.room:room-ktx:2.8.4")
    ksp("androidx.room:room-compiler:2.8.4")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    // Kyant0 AndroidLiquidGlass (backdrop): genuine refraction/lens glass via RuntimeShader + RenderEffect.
    implementation("io.github.kyant0:backdrop:1.0.6")
    implementation("io.github.kyant0:shapes:1.2.0")   // RoundedRectangle / Capsule (rounded-rect SDF for lens)

    // Parity tests (JVM/Robolectric): native port vs. the original app logic and services.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.room:room-testing:2.8.4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.compose.ui:ui-tooling-preview")
}
