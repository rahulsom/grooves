plugins {
    alias(libs.plugins.errorprone)
    id("war")
}

version = "0.1"

dependencies {
    annotationProcessor(libs.lombok)

    compileOnly(libs.jetbrains.annotations)
    compileOnly(libs.lombok)

    implementation(libs.jspecify)
    implementation(libs.lang3)
    implementation(libs.rxjava.core)
    implementation(libs.rxjava.reactivestreams)
    implementation(libs.slf4j.api)
    implementation(project(":grooves-example-test"))
    implementation(project(":grooves-java"))

    providedCompile(libs.javaee.api)
    providedCompile(libs.jaxb.api)

    testImplementation(libs.junit.api)
    testImplementation(libs.junit.params)
    testImplementation(libs.testcontainers.junit.jupiter)
    testImplementation(platform(libs.testcontainers.bom))

    testRuntimeOnly(libs.junit.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
}

val deploymentArchive = tasks.war.flatMap { it.archiveFile }

tasks.test {
    useJUnitPlatform()
    inputs
        .files(deploymentArchive)
        .withPropertyName("deploymentArchive")
        .withNormalizer(ClasspathNormalizer::class.java)
    systemProperty("war.file.path", deploymentArchive.get().asFile.absolutePath)

    // Docker configuration for Mac ARM
    val isMacArm = System.getProperty("os.name").contains("Mac") && System.getProperty("os.arch") == "aarch64"
    if (isMacArm) {
        environment("DOCKER_HOST", "unix://${System.getenv("HOME")}/.docker/run/docker.sock")
    }
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(libs.versions.jdk.get()))
    }
}