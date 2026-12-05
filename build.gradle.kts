plugins {
    java
    application
    id("com.gradleup.shadow") version "8.3.6"
    // org.beryx.runtime (jlink/jpackage) is added in Phase 14 — packaging.
}

group = "com.kayde"
version = providers.gradleProperty("appVersion").getOrElse("0.1.0")

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

val flatlafVersion = "3.8"
val jacksonVersion = "2.18.2"

dependencies {
    implementation("com.formdev:flatlaf:${flatlafVersion}")
    implementation("com.formdev:flatlaf-extras:${flatlafVersion}")
    // No database driver and no credential of any kind ships in this app:
    // every read and write goes through the web app's API.
    implementation("net.java.dev.jna:jna-platform:5.14.0")
    implementation("com.fasterxml.jackson.core:jackson-databind:${jacksonVersion}")
    implementation("org.commonmark:commonmark:0.24.0")
    implementation("org.commonmark:commonmark-ext-gfm-tables:0.24.0")
    implementation("org.scilab.forge:jlatexmath:1.0.7")
    implementation("com.h2database:h2:2.3.232")
    implementation("com.miglayout:miglayout-swing:5.3")
    implementation("org.slf4j:slf4j-api:2.0.16")
    implementation("org.slf4j:slf4j-jdk14:2.0.16")

    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
    testImplementation("org.assertj:assertj-core:3.26.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

application {
    mainClass = "com.kayde.quizrenderer.App"
}

tasks.test {
    useJUnitPlatform()
    jvmArgs("-Dfile.encoding=UTF-8")
    // Tests use their own app-data folder (config, saved session, offline
    // store) so they never touch the one belonging to the real app.
    systemProperty("qr.configDir", layout.buildDirectory.dir("test-app-data").get().asFile.absolutePath)
    testLogging {
        events("failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

tasks.withType<Jar>().configureEach {
    manifest.attributes["Implementation-Version"] = project.version.toString()
}

// ── Packaging ────────────────────────────────────────────────────────────────
// Fat JAR:     gradlew shadowJar  → build/libs/quiz-renderer-java-<v>-all.jar
//              java -jar build/libs/quiz-renderer-java-<v>-all.jar
// App image:   gradlew appUpdateZip → build/distributions/quiz-renderer-java-<v>-windows-x64.zip
//              (that archive is what the in-app updater downloads)
// Installer:   gradlew jpackageInstaller → build/installer/Quiz Renderer-<v>.msi
//
// jpackage comes from the Java 21 toolchain, not from PATH: a machine can have
// an older JDK first on PATH, and jpackage only packages for its own version.
// The MSI is a per-user install (like VS Code), which is what lets the in-app
// updater replace files without a UAC prompt.
val jpackageInput = layout.buildDirectory.dir("jpackage-input")
val appImageDirectory = layout.buildDirectory.dir("app-image")
val jpackageExecutable = javaToolchains.launcherFor {
    languageVersion.set(JavaLanguageVersion.of(21))
}.map { it.metadata.installationPath.file("bin/jpackage.exe").asFile.absolutePath }

tasks.register<Copy>("prepareJpackageInput") {
    dependsOn(tasks.named("shadowJar"))
    doFirst {
        delete(jpackageInput)
    }
    from(tasks.named<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("shadowJar").flatMap { it.archiveFile })
    into(jpackageInput)
}

tasks.register<Exec>("jpackageAppImage") {
    dependsOn("prepareJpackageInput")
    group = "distribution"
    description = "Builds a Windows app image for in-place updates."
    doFirst {
        val dest = appImageDirectory.get().asFile
        delete(dest)
        dest.mkdirs()
        val input = jpackageInput.get().asFile
        val jarName = input.listFiles()?.firstOrNull { it.extension == "jar" }?.name
            ?: throw GradleException("fat jar not found in $input")
        commandLine(
            jpackageExecutable.get(),
            "--type", "app-image",
            "--name", "Quiz Renderer",
            "--app-version", version.toString(),
            "--description", "Quiz Renderer desktop client",
            "--vendor", "Kayden Lee",
            "--input", input.absolutePath,
            "--main-jar", jarName,
            "--main-class", application.mainClass.get(),
            "--jlink-options", "--strip-debug --no-man-pages --no-header-files",
            "--dest", dest.absolutePath
        )
    }
}

tasks.register<Zip>("appUpdateZip") {
    dependsOn("jpackageAppImage")
    group = "distribution"
    description = "Creates the Windows app-image archive consumed by the in-app updater."
    from(appImageDirectory.map { it.dir("Quiz Renderer") })
    archiveFileName.set("quiz-renderer-java-${project.version}-windows-x64.zip")
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

tasks.register<Exec>("jpackageInstaller") {
    dependsOn("prepareJpackageInput")
    group = "distribution"
    description = "Builds the Windows installer with jpackage (requires JDK 21 jpackage on PATH)."
    val wixResources = layout.projectDirectory.dir("packaging/wix")
    doFirst {
        val dest = layout.buildDirectory.dir("installer").get().asFile
        dest.mkdirs()
        val input = jpackageInput.get().asFile
        val jarName = input.listFiles()?.firstOrNull { it.extension == "jar" }?.name
            ?: throw GradleException("fat jar not found in $input")
        commandLine(
            jpackageExecutable.get(),
            "--type", "msi",
            "--name", "Quiz Renderer",
            "--app-version", version.toString(),
            "--description", "Quiz Renderer desktop client",
            "--vendor", "Kayden Lee",
            "--input", input.absolutePath,
            "--main-jar", jarName,
            "--main-class", application.mainClass.get(),
            "--jlink-options", "--strip-debug --no-man-pages --no-header-files",
            // Adds the "Run Quiz Renderer" box to the installer's last page.
            "--resource-dir", wixResources.asFile.absolutePath,
            "--dest", dest.absolutePath,
            "--win-dir-chooser",
            "--win-menu",
            "--win-menu-group", "Quiz Renderer",
            "--win-shortcut",
            "--win-per-user-install"
        )
    }
}
