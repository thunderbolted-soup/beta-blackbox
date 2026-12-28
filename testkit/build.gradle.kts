plugins {
    id("fabric-loom") version "1.17.20"
    id("babric-loom-extension") version "1.17.4"
}
base.archivesName = "testkit"
repositories {
    maven("https://maven.glass-launcher.net/snapshots/")
    maven("https://maven.glass-launcher.net/releases/")
    maven("https://maven.glass-launcher.net/babric")
    maven("https://maven.minecraftforge.net/")
    maven("https://jitpack.io/")
    mavenCentral()
    exclusiveContent {
        forRepository { maven("https://api.modrinth.com/maven") }
        filter { includeGroup("maven.modrinth") }
    }
}
dependencies {
    minecraft("com.mojang:minecraft:b1.7.3")
    mappings("net.glasslauncher:biny:b1.7.3+e0778a3:v2")
    modImplementation("net.fabricmc:fabric-loader:0.19.5")
    modImplementation("net.modificationstation:StationAPI:2.0.0-alpha.6.4")
    compileOnly("org.slf4j:slf4j-api:1.8.0-beta4")
    compileOnly(project(":core")) // at run time it is inside the mod
}
configurations.all { exclude("babric") }
tasks.compileJava { options.release = 21 }
tasks.processResources {
    inputs.property("version", project.version)
    filesMatching("fabric.mod.json") { expand("version" to project.version) }
}
