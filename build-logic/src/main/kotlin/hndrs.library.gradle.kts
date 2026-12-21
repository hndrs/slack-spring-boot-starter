plugins {
    id("hndrs.kotlin")
    `java-library`
    id("org.jetbrains.dokka")
    id("com.vanniktech.maven.publish")
}

dependencies {
    api(platform(versionCatalogs.named("libs").findLibrary("spring-bom").get()))
}

mavenPublishing {
    publishToMavenCentral()
    if (providers.gradleProperty("isRelease").orNull.toBoolean()) signAllPublications()
}
