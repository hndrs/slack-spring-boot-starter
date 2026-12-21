import com.vanniktech.maven.publish.MavenPublishBaseExtension

plugins {
    kotlin("jvm") apply false
    kotlin("kapt") apply false
    kotlin("plugin.spring") apply false
    id("org.jetbrains.dokka") version "2.3.1" apply false
    id("com.vanniktech.maven.publish") version "0.37.0" apply false
    id("dev.detekt") version "2.0.0-alpha.8" apply false
    id("org.sonarqube") version "7.6.0.18749"
}

sonar {
    properties {
        property("sonar.projectKey", "hndrs_slack-spring-boot-starter")
        property("sonar.organization", "hndrs")
        property("sonar.host.url", "https://sonarcloud.io")
    }
}

val springBootVersion = providers.gradleProperty("springBootVersion").get()
val release = providers.gradleProperty("isRelease").orNull.toBoolean()
val starterVersion = file("version.txt").readText().trim() + if (release) "" else "-SNAPSHOT"

subprojects {
    group = "io.hndrs.slack"
    version = starterVersion
    repositories { mavenCentral() }
    apply(plugin = "org.jetbrains.kotlin.jvm")
    apply(plugin = "jacoco")
    apply(plugin = "dev.detekt")
    extensions.configure<dev.detekt.gradle.extensions.DetektExtension> {
        buildUponDefaultConfig.set(true)
        ignoreFailures.set(true)
        config.setFrom(rootProject.file("detekt.yml"))
    }
    extensions.configure<JavaPluginExtension> {
        toolchain.languageVersion.set(JavaLanguageVersion.of(17))
    }
    val library = name != "slack-spring-boot-starter-sample"
    if (library) {
        apply(plugin = "java-library")
        apply(plugin = "org.jetbrains.dokka")
        apply(plugin = "com.vanniktech.maven.publish")
        extensions.configure<MavenPublishBaseExtension> {
            publishToMavenCentral()
            if (release) signAllPublications()
            pom {
                name.set(project.name)
                description.set("Spring Boot integration for Slack applications")
                url.set("https://github.com/hndrs/slack-spring-boot-starter")
                licenses { license {
                    name.set("MIT License")
                    url.set("https://opensource.org/licenses/MIT")
                } }
                developers { developer {
                    id.set("marvinschramm")
                    name.set("Marvin Schramm")
                } }
                scm {
                    url.set("https://github.com/hndrs/slack-spring-boot-starter")
                    connection.set("scm:git:https://github.com/hndrs/slack-spring-boot-starter.git")
                }
            }
        }
    }
    dependencies {
        add(if (library) "api" else "implementation", platform("org.springframework.boot:spring-boot-dependencies:$springBootVersion"))
        add("testImplementation", "io.kotest:kotest-assertions-core:6.3.0")
        add("testImplementation", "io.mockk:mockk:1.14.13")
        add("testRuntimeOnly", "org.junit.platform:junit-platform-launcher")
    }
    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        systemProperty("user.home", temporaryDir.absolutePath)
        environment.keys.removeAll { it.startsWith("SLACK_APP_") || it.startsWith("SLACK_APPLICATION_") }
    }
    tasks.withType<JacocoReport>().configureEach {
        reports.xml.required.set(true)
    }
}

// The embedded-server tests in the sample also exercise the library classes.
val sample = project(":slack-spring-boot-starter-sample")
val integrationTest = sample.tasks.named<Test>("test")
subprojects.filter { it != sample }.forEach { library ->
    library.tasks.named<JacocoReport>("jacocoTestReport") {
        dependsOn(integrationTest)
        executionData(integrationTest.get())
    }
}

// Handler integration tests exercise the core capabilities through Spring's registry.
val autoConfigurationTest = project(":slack-spring-boot-autoconfigure").tasks.named<Test>("test")
project(":slack-spring-boot").tasks.named<JacocoReport>("jacocoTestReport") {
    dependsOn(autoConfigurationTest)
    executionData(autoConfigurationTest.get())
}
