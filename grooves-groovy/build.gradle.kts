plugins {
    alias(libs.plugins.errorprone)
    id("java-library")
    id("groovy")
    alias(libs.plugins.waena.published)
}

description = "Support for completeness of queries in Groovy code"

dependencies {
    api(libs.jspecify)
    api(project(":grooves-api"))

    implementation(libs.groovy)

    testImplementation(libs.junit.api)
    testImplementation(libs.rxjava.core)
    testImplementation(libs.rxjava.reactivestreams)

    testRuntimeOnly(libs.jetbrains.annotations)
    testRuntimeOnly(libs.junit.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.withType<Test> {
    useJUnitPlatform()
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(libs.versions.jdk.get()))
    }
}