pluginManagement {
    val kotlinVersion = providers.gradleProperty("kotlinVersion").get()
    val springBootVersion = providers.gradleProperty("springBootVersion").get()
    plugins {
        kotlin("jvm") version kotlinVersion
        kotlin("plugin.spring") version kotlinVersion
        kotlin("kapt") version kotlinVersion
        id("org.springframework.boot") version springBootVersion
    }
}

rootProject.name = "SlackSpringBoot"

//starter
include("slack-spring-boot-starter")
project(":slack-spring-boot-starter").projectDir = File("starter/slack-spring-boot-starter")
include("slack-spring-boot-autoconfigure")
project(":slack-spring-boot-autoconfigure").projectDir = File("starter/slack-spring-boot-autoconfigure")
include("slack-spring-boot")
project(":slack-spring-boot").projectDir = File("starter/slack-spring-boot")

//Samples
include("slack-spring-boot-starter-sample")
project(":slack-spring-boot-starter-sample").projectDir = File("samples/slack-spring-boot-starter-sample")

include("slack-spring-boot-webhook")
project(":slack-spring-boot-webhook").projectDir = file("starter/slack-spring-boot-webhook")
