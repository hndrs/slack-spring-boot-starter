pluginManagement {
    includeBuild("build-logic")
}

plugins {
    id("io.hndrs.publishing-info") version "4.0.0"
}

dependencyResolutionManagement {
    repositories { mavenCentral() }
}

publishingInfo {
    github("hndrs/slack-spring-boot-starter")
    license("MIT")
    developer("Marvin Schramm", id = "marvinschramm")
    contributor("Ben Denger")
    contributor("Alexander Militzer")
}

rootProject.name = "SlackSpringBoot"

fun module(directory: String, name: String) {
    include(name)
    project(":$name").projectDir = file("$directory/$name")
}

module("starter", "slack-spring-boot")
module("starter", "slack-spring-boot-autoconfigure")
module("starter", "slack-spring-boot-webhook")
module("starter", "slack-spring-boot-starter")
module("samples", "slack-spring-boot-starter-sample")
