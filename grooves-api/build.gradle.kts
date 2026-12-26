plugins {
    alias(libs.plugins.errorprone)
    id("java-library")
    id("org.jetbrains.kotlin.jvm")
    alias(libs.plugins.waena.published)
}

description = "APIs that help in computation of Grooves based Snapshots"

dependencies {
    annotationProcessor(libs.lombok)

    api(project(":grooves-types"))
    api(libs.jspecify)

    compileOnly(libs.groovy)
    compileOnly(libs.jetbrains.annotations)
    compileOnly(libs.lombok)

    api(libs.rxjava3)
    implementation(project(":grooves-core"))
    implementation(libs.slf4j.api)
}

tasks.withType<Javadoc>().configureEach {
    options {
        (this as StandardJavadocDocletOptions).addStringOption("Xdoclint:none", "-quiet")
    }
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(libs.versions.jdk.get()))
    }
}