// Top-level build file. AGP 9 brings its own Kotlin; only the Compose compiler and KSP are declared here.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}
