// Top-level build file: plugin versions plus lint, static analysis and coverage shared by every module.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.ktlint) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.kover) apply false
}

subprojects {
    if (path == ":core" || path == ":feature") return@subprojects
    apply(plugin = "org.jlleitschuh.gradle.ktlint")
    apply(plugin = "io.gitlab.arturbosch.detekt")

    extensions.configure<io.gitlab.arturbosch.detekt.extensions.DetektExtension> {
        buildUponDefaultConfig = true
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
        source.setFrom("src/main/java", "src/main/kotlin", "src/test/java", "src/test/kotlin")
        // Findings carried over from M1 code are frozen here; anything new fails the build.
        baseline = file("detekt-baseline.xml")
    }
    // detekt 1.23.8 is built on Kotlin 2.0.21; keep its own classpath on that compiler.
    configurations.matching { it.name == "detekt" }.configureEach {
        resolutionStrategy.eachDependency {
            if (requested.group == "org.jetbrains.kotlin") useVersion("2.0.21")
        }
    }
    // The PICO SDK ships its own Compose UI; the stock artifacts must never come back in.
    configurations.configureEach {
        if (name != "detekt") {
            resolutionStrategy {
                exclude("androidx.compose.ui", "ui")
                exclude("androidx.compose.ui", "ui-graphics")
                exclude("androidx.compose.ui", "ui-text")
                exclude("androidx.compose.foundation", "foundation")
            }
        }
    }
}
