plugins {
    kotlin("jvm")
    jacoco
    id("dev.detekt")
}

group = "io.hndrs.slack"
val release = providers.gradleProperty("isRelease").orNull.toBoolean()
val baseVersion = providers.fileContents(layout.settingsDirectory.file("version.txt")).asText.get().trim()
version = if (release) baseVersion else "$baseVersion-SNAPSHOT"

kotlin { jvmToolchain(17) }

detekt {
    buildUponDefaultConfig.set(true)
    ignoreFailures.set(true)
    config.setFrom(layout.settingsDirectory.file("detekt.yml"))
}

val catalog = versionCatalogs.named("libs")
dependencies {
    testImplementation(catalog.findLibrary("kotest-assertions").get())
    testImplementation(catalog.findLibrary("kotest-runner").get())
    testImplementation(catalog.findLibrary("mockk").get())
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    systemProperty("user.home", temporaryDir.absolutePath)
    environment.keys.removeAll { it.startsWith("SLACK_APP_") || it.startsWith("SLACK_APPLICATION_") }
}
