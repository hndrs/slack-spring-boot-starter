plugins {
    id("hndrs.library")
    kotlin("kapt")
}

description = "Spring Boot auto-configuration for Slack applications"

dependencies {
    api(project(":slack-spring-boot"))

    implementation("org.springframework.boot:spring-boot")
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-autoconfigure")
    kapt(libs.spring.processor)

    implementation("org.jetbrains.kotlin:kotlin-stdlib")
    implementation("org.jetbrains.kotlin:kotlin-reflect")

    testImplementation("org.springframework.boot:spring-boot-starter-test") {
        exclude("junit:junit")
    }
    testImplementation("org.springframework.boot:spring-boot-starter-actuator")
    testImplementation("io.micrometer:micrometer-tracing-bridge-otel")
    testImplementation("io.opentelemetry:opentelemetry-sdk-testing")
    testImplementation(libs.commons.io)
}
