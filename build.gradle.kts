subprojects {
    version = rootProject.property("version") as String
    tasks.withType<JavaCompile>().configureEach { options.encoding = "UTF-8" }
}
