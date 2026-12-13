plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "ai.thatched.greenlight"
    compileSdk = 35

    defaultConfig {
        applicationId = "ai.thatched.greenlight"
        minSdk = 35
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Film capture only (-PfilmCapture): plain http to the local Worker at 10.0.2.2; store builds keep cleartext off.
        manifestPlaceholders["filmCleartext"] = providers.gradleProperty("filmCapture").isPresent.toString()
        ndk { abiFilters.add("arm64-v8a") }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Reproducible release: leave the git commit id out of the APK so a fresh clone builds the same bytes.
            vcsInfo.include = false
            // Film capture only (-PfilmCapture): same release code, debuggable so the DEBUG_* capture hooks answer.
            isDebuggable = providers.gradleProperty("filmCapture").isPresent
            // Test builds only: signed with the local debug key so T1 can install a release APK.
            // A store build swaps in an upload key kept outside git.
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    // Reproducible release: AGP otherwise adds an encrypted (randomised) dependency block to the APK signing block.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation("com.alphacephei:vosk-android:0.3.47@aar")
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    implementation(project(":core:spatial"))
    implementation(project(":core:model"))
    implementation(project(":core:data"))
    implementation(project(":core:designsystem"))
    implementation(project(":feature:gallery"))
    implementation(project(":feature:review"))
    implementation(project(":feature:report"))
    implementation(libs.koin.android)
    implementation(libs.androidx.core.ktx)
    implementation(platform(libs.spatial.bom))
    implementation(libs.spatial.core)
    implementation(libs.spatial.ui.platform)
    implementation(libs.spatial.ui.foundation)
    implementation(libs.spatial.ui.design)
    implementation(libs.spatial.ui.sense)
    implementation(libs.spatial.ui.tracking)
    implementation(libs.androidx.ui.tooling)
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.appcompat)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    debugImplementation(libs.androidx.ui.tooling.preview)
}
