import org.asciidoctor.gradle.model5.core.tasks.AsciidoctorTask
import org.asciidoctor.gradle.model5.jvm.extensions.AsciidoctorjGenericExtension
import org.asciidoctor.gradle.model5.jvm.toolchains.AsciidoctorjToolchain

plugins {
    base
    alias(libs.plugins.asciidoctor.jvm)
}

repositories {
    maven { setUrl("https://repo.spring.io/release") }
}

project.version = rootProject.version.toString()

val manualSource = file("src/docs/asciidoc")
val manualVersion = project.version.toString()
val springAsciidoctor = libs.spring.asciidoctor.get()
val groovesDiagrams = dependencies.project(path = ":grooves-diagrams")

asciidoc.toolchains.named<AsciidoctorjToolchain>("asciidoctorj") {
    useAsciidoctorj(libs.versions.asciidoctorj.get())
    asciidocExtensions.register<AsciidoctorjGenericExtension>("manualExtensions") {
        useModule(springAsciidoctor.module.toString(), springAsciidoctor.versionConstraint.requiredVersion)
        useModule(groovesDiagrams)
    }
}

val manual =
    asciidoc.publications.named("main") {
        sourceSet {
            setSourceDir(manualSource)
            sources("index.adoc")
            resources { include("*.css") }
            attributes {
                replaceAll(
                    mapOf(
                        "sourcedir" to rootDir.absolutePath,
                        "includedir" to manualSource.absolutePath,
                        "gradle-project-version" to manualVersion,
                        "toc" to "left",
                        "icons" to "font",
                        "stylesheet" to "grooves.css",
                        "source-highlighter" to "rouge",
                    ),
                )
            }
        }
        output("asciidoctorj", "html")
    }

val renderManual =
    tasks.named<AsciidoctorTask>(manual.get().taskNameFor("html")) {
        inputs.dir(manualSource).withPathSensitivity(PathSensitivity.RELATIVE)
        inputs.property("manualVersion", manualVersion)
    }
val manualOutput =
    providers
        .gradleProperty("manualOutput")
        .map { file(it) }
        .orElse(layout.buildDirectory.dir("manual").map { it.asFile })

tasks.register<Sync>("asciidoctor") {
    group = "documentation"
    description = "Renders the HTML manual."
    dependsOn(renderManual)
    from(renderManual.flatMap { it.outputDir })
    from(rootProject.layout.projectDirectory.dir("grooves-site/public")) {
        include("favicon.svg", "grooves-wordmark.svg")
    }
    into(manualOutput)
}

tasks.named("check").configure {
    dependsOn("asciidoctor")
}