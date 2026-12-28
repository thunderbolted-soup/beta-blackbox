plugins {
    id("fabric-loom") version "1.17.20"
    id("babric-loom-extension") version "1.17.4"
}
base.archivesName = "blackbox"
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
    modImplementation("net.glasslauncher.mods:GlassConfigAPI:3.2.5")
    implementation("org.slf4j:slf4j-api:1.8.0-beta4")
    compileOnly("org.apache.logging.log4j:log4j-core:2.16.0")
    implementation(project(":core"))
}
configurations.all { exclude("babric") }
tasks.compileJava { options.release = 21 }
tasks.processResources {
    val told = mapOf("version" to project.version, "repo_url" to rootProject.property("repo_url"))
    inputs.properties(told)
    filesMatching("fabric.mod.json") { expand(told) }
    // the game reads its dictionaries as ISO-8859-1, so other letters have to be written as \\u0416
    filteringCharset = "UTF-8"
    filesMatching("**/ru_RU.lang") { filter<org.apache.tools.ant.filters.EscapeUnicode>() }
}
// the core travels inside the mod
tasks.jar {
    dependsOn(":core:classes")
    from(project(":core").layout.buildDirectory.dir("classes/java/main"))
    from(rootProject.file("LICENSE"))
}
