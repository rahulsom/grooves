plugins {
    alias(libs.plugins.errorprone)
    id("java-library")
    alias(libs.plugins.waena.published)
}

description = "AspectJ Support for Java implementations of Grooves"

dependencies {
    api(libs.jspecify)
    api(project(":grooves-api"))

    compileOnly(libs.jetbrains.annotations)

    implementation(libs.google.autoservice)

    testImplementation(libs.google.compiletesting)
    testImplementation(libs.rxjava.core)
    testImplementation(libs.rxjava.reactivestreams)

    testRuntimeOnly(libs.jetbrains.annotations)
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(libs.versions.jdk.get()))
    }
}