plugins { kotlin("kapt") }

dependencies {
    kapt("org.springframework.boot:spring-boot-configuration-processor:${providers.gradleProperty("springBootVersion").get()}")
    api("com.slack.api:slack-api-client:1.61.0")
    implementation("org.springframework.boot:spring-boot-autoconfigure")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
}
