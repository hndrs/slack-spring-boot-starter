plugins {
    id("hndrs.library")
}

description = "Slack event, command and interaction handling for Spring Boot"

dependencies {
    api(libs.slack.client)
    api(libs.slack.kotlin)

    compileOnly("org.springframework.boot:spring-boot-starter-logging")
    compileOnly("org.springframework.boot:spring-boot-starter-webmvc")
    api("io.micrometer:micrometer-observation")

    implementation(libs.commons.codec)
    implementation(libs.commons.io)

    implementation("tools.jackson.module:jackson-module-kotlin")

    implementation("org.jetbrains.kotlin:kotlin-stdlib")
    implementation("org.jetbrains.kotlin:kotlin-reflect")

    testImplementation("org.springframework.boot:spring-boot-starter-webmvc")
    testImplementation("io.micrometer:micrometer-core")
    testImplementation("org.springframework.boot:spring-boot-starter-test") {
        exclude(group = "org.junit.vintage", module = "junit-vintage-engine")
        exclude(module = "junit")
        exclude(module = "mockito-core")
    }
}
