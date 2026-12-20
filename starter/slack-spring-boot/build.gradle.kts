dependencies {
    api("com.slack.api:slack-api-client:1.61.0")
    api("com.slack.api:slack-api-client-kotlin-extension:1.61.0")

    compileOnly("org.springframework.boot:spring-boot-starter-logging")
    compileOnly("org.springframework.boot:spring-boot-starter-webmvc")
    compileOnly("io.micrometer:micrometer-core")

    implementation("commons-codec:commons-codec:1.21.0")
    implementation("commons-io:commons-io:2.21.0")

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
