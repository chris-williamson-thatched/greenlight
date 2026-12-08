plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kover)
}
android {
    namespace = "ai.thatched.greenlight.core.data"
    compileSdk = 35
    defaultConfig { minSdk = 35 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions { jvmTarget = "11" }
}
dependencies {
    api(project(":core:model"))
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.koin.core)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(project(":core:testing"))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.junit)
    // Vosk speech (Apache-2.0): the app ships vosk-android; host code and tests use the desktop jar (same org.vosk API).
    compileOnly("com.alphacephei:vosk:0.3.38")
    testImplementation("com.alphacephei:vosk:0.3.38")
}

// VoiceNoteRecorderTest feeds a recorded WAV through the real small English model when it is unpacked here.
tasks.withType<Test>().configureEach {
    systemProperty("vosk.model", rootProject.file("../voskdl/vosk-model-small-en-us-0.15").absolutePath)
    testLogging { showStandardStreams = true }
}

ksp { arg("room.generateKotlin", "true") }

kover {
    reports {
        filters { excludes { classes("*_Impl*", "*GreenlightDatabase*", "*Dao*", "*SettingsStore*", "*DataModuleKt*", "*AssetEntity*") } }
        verify { rule { minBound(80) } }
    }
}
