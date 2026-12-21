plugins {
    `jacoco-report-aggregation`
    alias(libs.plugins.sonar)
    alias(libs.plugins.kotlin.jvm) apply false
}

dependencies {
    // The sample consumes the starter and its entire library dependency graph.
    jacocoAggregation(project(":slack-spring-boot-starter-sample"))
}

reporting {
    reports {
        register<JacocoCoverageReport>("testCodeCoverageReport") {
            testSuiteName = "test"
        }
    }
}

val coverageXml = layout.buildDirectory.file("reports/jacoco/aggregate.xml")
val aggregateCoverage = tasks.named<JacocoReport>("testCodeCoverageReport") {
    reports.xml.outputLocation = coverageXml
}

tasks.named("sonar") {
    dependsOn(aggregateCoverage)
}

sonar {
    properties {
        property("sonar.projectKey", "hndrs_slack-spring-boot-starter")
        property("sonar.organization", "hndrs")
        property("sonar.host.url", "https://sonarcloud.io")
        property("sonar.coverage.jacoco.xmlReportPaths", coverageXml.get().asFile.absolutePath)
    }
}
