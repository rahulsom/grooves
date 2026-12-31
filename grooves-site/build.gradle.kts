tasks.register<Exec>("npmInstall") {
    group = "node"
    description = "Installs node modules"
    commandLine("./npmw", "install")
    workingDir = file(".")
    inputs.file("package.json")
    inputs.file("package-lock.json")
    outputs.dir("node_modules")
    dependsOn(rootProject.tasks.named("spotlessTypescript"))
}

tasks.register<Exec>("build") {
    group = "build"
    description = "Builds the site"
    commandLine("./npmw", "run", "build")
    workingDir = file(".")

    inputs.dir("src")
    inputs.dir("public")
    inputs.files("index.html", "package.json", "package-lock.json", "vite.config.js")
    outputs.dir("dist")

    dependsOn("npmInstall")
}

tasks.register<Delete>("clean") {
    group = "build"
    description = "Cleans the site distribution"
    delete("dist")
}