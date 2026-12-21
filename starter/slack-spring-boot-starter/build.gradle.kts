plugins {
    id("hndrs.library")
}

description = "Spring Boot starter for Slack applications"

dependencies {
    api(project(":slack-spring-boot-autoconfigure"))
    api(project(":slack-spring-boot"))
    api(project(":slack-spring-boot-webhook"))
    api("org.springframework.boot:spring-boot-starter-webmvc")
    api("tools.jackson.module:jackson-module-kotlin")
}
