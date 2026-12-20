plugins { kotlin("kapt") }

dependencies {
    api(project(":slack-spring-boot"))

    implementation("org.springframework.boot:spring-boot")
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-autoconfigure")
    kapt("org.springframework.boot:spring-boot-configuration-processor:${providers.gradleProperty("springBootVersion").get()}")


    implementation("org.jetbrains.kotlin:kotlin-stdlib")
    implementation("org.jetbrains.kotlin:kotlin-reflect")

    testImplementation("org.springframework.boot:spring-boot-starter-test") {
        exclude("junit:junit")
    }
    testImplementation("org.springframework.boot:spring-boot-starter-actuator")
    testImplementation("commons-io:commons-io:2.21.0")

}
