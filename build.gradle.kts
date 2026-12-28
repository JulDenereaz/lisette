plugins {
    // AGP 9 compiles Kotlin itself, so there is no separate Kotlin plugin.
    alias(libs.plugins.android.application) apply false
}
