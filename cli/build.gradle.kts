plugins { application }
repositories { mavenCentral() }

// The ordinary DuckDB jar unpacks 43 MB into %TEMP% on every start and Windows never lets it delete them. So the
// classes come from "nolib", and the library of this machine is unpacked once, beside them. See docs/adr/0012.
val duckdb = "org.duckdb:duckdb_jdbc:2.0.1.0"
val os = System.getProperty("os.name").lowercase()
val arm = System.getProperty("os.arch") in setOf("aarch64", "arm64")
val platform = (if (os.startsWith("windows")) "windows" else if (os.startsWith("mac")) "macos" else "linux") +
        (if (arm) "_arm64" else "_amd64")
val native by configurations.creating { isTransitive = false }

dependencies {
    implementation(project(":core"))
    implementation("$duckdb:nolib")
    native("$duckdb:$platform")
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val unpackNative by tasks.registering(Sync::class) {
    from({ native.map { zipTree(it) } }) { include("libduckdb_java.so_*") }
    into(layout.buildDirectory.dir("native"))
    includeEmptyDirs = false
}
distributions.main {
    contents {
        from(unpackNative) { into("lib") }
        from(rootProject.file("LICENSE"))
        from("dist/THIRD-PARTY.txt")
    }
}

// the driver looks for this name on java.library.path when its jar has no library beside it, as in the Gradle cache
val testNative by tasks.registering(Sync::class) {
    from(unpackNative) { rename { System.mapLibraryName("duckdb_java") } }
    into(layout.buildDirectory.dir("test-native"))
}
tasks.test {
    useJUnitPlatform()
    dependsOn(testNative)
    systemProperty("java.library.path", layout.buildDirectory.dir("test-native").get().asFile.path)
}
application {
    mainClass = "blackbox.cli.Main"
    applicationName = "bbx"
    applicationDefaultJvmArgs = listOf("-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1")
}
