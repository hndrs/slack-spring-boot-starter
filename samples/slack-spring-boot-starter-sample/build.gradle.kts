plugins {
    id("hndrs.kotlin")
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.spring.kotlin)
}

dependencies {
    implementation(platform(libs.spring.bom))
    implementation(project(":slack-spring-boot-starter"))
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
}
