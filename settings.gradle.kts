pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/")
        maven("https://maven.glass-launcher.net/babric")
        mavenCentral()
        gradlePluginPortal()
    }
}
rootProject.name = "beta-blackbox"
include("core", "cli", "mod", "testkit", "agent")
