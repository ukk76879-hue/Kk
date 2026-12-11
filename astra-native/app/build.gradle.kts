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
        minSdk = 26
        targetSdk = 35
        versionCode = 200
        versionName = "2.0"
    }

    // Release signing for the production package. Supplied by environment (CI secrets / local file);
    // never committed. Same variable names as the GRIT patch workflow.
    val ks = System.getenv("SIGN_KEYSTORE")
    signingConfigs {
        if (ks != null) create("production") {
            storeFile = file(ks); storePassword = System.getenv("SIGN_KEYSTORE_PASS")
            keyAlias = System.getenv("SIGN_KEY_ALIAS"); keyPassword = System.getenv("SIGN_KEY_PASS")
        }
    }

    flavorDimensions += "channel"
    productFlavors {
        // Side-by-side test build: can never replace or erase the installed app or its data.
        create("preview") {
            dimension = "channel"; applicationId = "com.grit.app.nativepreview"; versionNameSuffix = "-preview"
            manifestPlaceholders += mapOf("appLabel" to "Astra Native Preview", "allowBackup" to "false")
        }
        // Final release: original package id, so it installs as an update of the existing app (same
        // key required) and keeps its data directory, accessibility grant and notification channels.
        create("production") {
            dimension = "channel"; applicationId = "com.grit.app"
            manifestPlaceholders += mapOf("appLabel" to "Astra", "allowBackup" to "true")   // original app: allowBackup=true
        }
    }

    buildTypes {
        debug { isMinifyEnabled = false }
        release {
            // R8 full mode (AGP 8 default), resource shrinking, baseline profile.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("production") ?: signingConfigs.getByName("debug")
        }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { abortOnError = true; checkReleaseBuilds = false }
    packaging { resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "DebugProbesKt.bin", "kotlin-tooling-metadata.json") }
    testOptions { unitTests {
        isIncludeAndroidResources = true
        // Robolectric keeps a download lock in user.home; allow redirecting it when HOME is read-only.
        all { t -> System.getenv("ROBOLECTRIC_HOME")?.let { t.systemProperty("user.home", it) }; t.jvmArgs("-XX:+EnableDynamicAgentLoading")
            t.forkEvery = 1   // app singletons (store, DataStore) are per process: one JVM per test class
        }
    } }
}

kotlin { jvmToolchain(17) }
// Kyant backdrop ships Java 21 bytecode (desugared by D8 for the APK); JVM tests must run on 21.
val testJdk = extensions.getByType<JavaToolchainService>().launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) }
tasks.withType<Test>().configureEach { javaLauncher.set(testJdk) }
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
    // Whole-app UI regression (Robolectric + Compose UI test).
    testImplementation(platform("androidx.compose:compose-bom:2026.03.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")   // test host activity; debug builds only
}
