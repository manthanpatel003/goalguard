plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
}
// Optional short output path, for checkouts deep enough to hit Windows path limits.
providers.gradleProperty("goalguard.buildRoot").orNull?.let { root ->
    allprojects { layout.buildDirectory.set(File(root, name)) }
}
