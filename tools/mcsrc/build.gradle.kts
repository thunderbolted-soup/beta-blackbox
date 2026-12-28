plugins {
	id("fabric-loom") version "1.17.20"
	id("babric-loom-extension") version "1.17.4"
}

base.archivesName = "mcsrc"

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
}

configurations.all { exclude("babric") }

java {
	sourceCompatibility = JavaVersion.VERSION_17
	targetCompatibility = JavaVersion.VERSION_17
}
