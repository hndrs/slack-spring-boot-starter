plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(libs.kotlin.gradle)
    implementation(libs.detekt.gradle)
    implementation(libs.dokka.gradle)
    implementation(libs.publishing.gradle)
}
