import com.adarshr.gradle.testlogger.TestLoggerExtension
import com.adarshr.gradle.testlogger.theme.ThemeType
import net.ltgt.gradle.errorprone.errorprone

buildscript {
    dependencies {
        components {
            // spotless brings jgit 7.x which is incompatible with jreleaser.
            // Removing jgit from spotless's metadata lets jreleaser be the sole provider.
            listOf("com.diffplug.spotless:spotless-plugin-gradle", "com.diffplug.spotless:spotless-lib-extra").forEach { module ->
                withModule(module) {
                    allVariants {
                        withDependencies {
                            removeAll { dependency -> dependency.group == "org.eclipse.jgit" }
                        }
                    }
                }
            }
        }
    }
}

plugins {
    alias(libs.plugins.waena.root)
    alias(libs.plugins.errorprone) apply false
    alias(libs.plugins.waena.published) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.allopen) apply false
    alias(libs.plugins.sonarqube)
    alias(libs.plugins.spotless)
    alias(libs.plugins.spring.boot) apply false
    alias(libs.plugins.spring.dependency.management) apply false
    alias(libs.plugins.testLogger) apply false
    id("com.github.rahulsom.grooves.count-tests")
}

allprojects {
    group = "com.github.rahulsom"
}

repositories {
    mavenCentral()
}

subprojects {
    repositories {
        mavenCentral()
    }

    normalization {
        runtimeClasspath {
            // Nebula writes build provenance to both the manifest and the module properties.
            val provenance =
                listOf(
                    "Built-By",
                    "Build-Date",
                    "Build-Date-UTC",
                    "Build-Host",
                    "Build-Id",
                    "Build-Job",
                    "Build-Number",
                    "Build-Timezone",
                    "Build-Url",
                )
            metaInf {
                provenance.forEach(::ignoreAttribute)
            }
            properties("META-INF/grooves-*.properties") {
                provenance.forEach(::ignoreProperty)
            }
        }
    }

    plugins.apply("checkstyle")
    plugins.apply("com.adarshr.test-logger")

    configure<CheckstyleExtension> {
        configFile = rootProject.file("gradle/checkstyle/checkstyle.xml")
        toolVersion =
            rootProject.libs.versions.checkstyle
                .get()
        maxWarnings = 0
        maxErrors = 0
    }

    configure<TestLoggerExtension> {
        theme =
            when (System.getProperty("idea.active")) {
                "true" -> ThemeType.PLAIN_PARALLEL
                else -> ThemeType.MOCHA_PARALLEL
            }
        slowThreshold = 5000
    }

    plugins.withId("net.ltgt.errorprone") {
        dependencies {
            add("errorprone", rootProject.libs.errorprone.core)
            add("errorprone", rootProject.libs.nullaway)
        }

        tasks.withType<JavaCompile>().configureEach {
            options.errorprone.enabled.set(name == "compileJava")
            options.errorprone {
                disableAllChecks.set(true)
                error("NullAway", "RequireExplicitNullMarking")
                option("NullAway:OnlyNullMarked", true)
                option("NullAway:JSpecifyMode", true)
                option("NullAway:TreatGeneratedAsUnannotated", true)
            }
        }
    }

    plugins.withId("groovy") {
        plugins.apply("codenarc")
    }

    plugins.withId("codenarc") {
        configure<CodeNarcExtension> {
            toolVersion = "4.0.0"
            configFile = rootProject.file("gradle/codenarc/codenarc.groovy")
        }
    }

    plugins.withId("java") {
        plugins.apply("jacoco")
    }

    plugins.withId("jacoco") {
        configure<JacocoPluginExtension> {
            toolVersion = "0.8.15"
        }

        tasks.withType<Test>().configureEach {
            finalizedBy("jacocoTestReport")
            configure<JacocoTaskExtension> {
                destinationFile = file("${layout.buildDirectory.get().asFile}/jacoco/test.exec")
            }
        }
    }

    var theProject = project
    var projectPath = theProject.name
    while (theProject.parent != rootProject) {
        projectPath = "${theProject.parent!!.name}-$projectPath"
        theProject = theProject.parent!!
    }

    sonarqube {
        properties {
            property("sonar.moduleKey", "com.github.rahulsom:grooves:$projectPath")
        }
    }
}

contacts {
    validateEmails = true
    with(addPerson("rahulsom@noreply.github.com")) {
        moniker("Rahul Somasunderam")
        roles("owner")
        github("https://github.com/rahulsom")
    }
}

spotless {
    java {
        palantirJavaFormat()
        target("**/*.java")
        targetExclude("**/build/**/*.java")
    }
    kotlinGradle {
        ktlint()
        target("**/*.gradle.kts")
    }
    kotlin {
        ktlint()
        target("**/*.kt")
        targetExclude("**/build/**/*.kt")
    }
    groovy {
        greclipse().configProperties("org.eclipse.jdt.core.formatter.tabulation.char=space")
        target("**/*.groovy")
        targetExclude("**/build/**/*.groovy")
    }
    yaml {
        prettier()
        target("**/*.yml")
        targetExclude(
            "**/build/**/*.yml",
            "**/node_modules/**",
        )
    }
    json {
        prettier()
        target("**/*.json")
        targetExclude(
            "**/.package-lock.json",
            "**/build/**/*.json",
            "**/node_modules/**",
            "**/package-lock.json",
            ".github/renovate.json",
        )
    }
    typescript {
        prettier()
        target("**/*.ts")
        targetExclude("**/build/**/*.ts", "**/node_modules/**/*.ts")
    }
}

tasks.named("spotlessYaml").configure {
    dependsOn(":grooves-site:npmInstall")
}