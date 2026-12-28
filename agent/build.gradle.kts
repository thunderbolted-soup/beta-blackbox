plugins { java }
repositories { mavenCentral() }
base.archivesName = "blackbox-agent"
dependencies {
    implementation(project(":core"))
    implementation("org.ow2.asm:asm-commons:9.10.1")
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
// the plain game runs on Java 8, see ADR-0040
tasks.compileJava { options.release = 8; options.compilerArgs.add("-Xlint:-options") }
tasks.test { useJUnitPlatform() }
// one jar: -javaagent takes no class path
tasks.jar {
    dependsOn(":core:classes")
    from(project(":core").layout.buildDirectory.dir("classes/java/main"))
    from({ configurations.runtimeClasspath.get().filter { it.name.startsWith("asm") }.map { zipTree(it) } }) { exclude("module-info.class", "META-INF/**") }
    manifest { attributes("Premain-Class" to "blackbox.agent.Agent") }
}
// for the modded game: ASM is there already and Fabric refuses to see it twice, the core comes with the mod
val thinJar by tasks.registering(Jar::class) {
    archiveClassifier = "thin"
    from(sourceSets.main.get().output)
    manifest { attributes("Premain-Class" to "blackbox.agent.Agent") }
}
tasks.assemble { dependsOn(thinJar) }
