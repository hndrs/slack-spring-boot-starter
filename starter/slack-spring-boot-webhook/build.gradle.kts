plugins {
    id("hndrs.library")
    kotlin("kapt")
}

description = "Slack incoming webhook support for Spring Boot"

dependencies {
    kapt(libs.spring.processor)
    api(libs.slack.client)
    implementation("org.springframework.boot:spring-boot-autoconfigure")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
}
