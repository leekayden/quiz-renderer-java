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

val flatlafVersion = "3.5.4"
val jacksonVersion = "2.18.2"

dependencies {
    implementation("com.formdev:flatlaf:${flatlafVersion}")
    implementation("com.formdev:flatlaf-extras:${flatlafVersion}")
    implementation("com.mysql:mysql-connector-j:9.3.0")
    implementation("com.zaxxer:HikariCP:7.0.1")
    implementation("com.fasterxml.jackson.core:jackson-databind:${jacksonVersion}")
    implementation("org.bouncycastle:bcprov-jdk18on:1.78.1")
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
// Installer:   gradlew jpackageInstaller → build/installer/quiz-renderer-java-<v>.exe
val jpackageInput = layout.buildDirectory.dir("jpackage-input")
val appImageDirectory = layout.buildDirectory.dir("app-image")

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
            "jpackage",
            "--type", "app-image",
            "--name", "quiz-renderer-java",
            "--app-version", version.toString(),
            "--input", input.absolutePath,
            "--main-jar", jarName,
            "--main-class", application.mainClass.get(),
            "--dest", dest.absolutePath
        )
    }
}

tasks.register<Zip>("appUpdateZip") {
    dependsOn("jpackageAppImage")
    group = "distribution"
    description = "Creates the Windows app-image archive consumed by the in-app updater."
    from(appImageDirectory.map { it.dir("quiz-renderer-java") })
    archiveFileName.set("quiz-renderer-java-${project.version}-windows-x64.zip")
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

tasks.register<Exec>("jpackageInstaller") {
    dependsOn("prepareJpackageInput")
    group = "distribution"
    description = "Builds the Windows installer with jpackage (requires JDK 21 jpackage on PATH)."
    doFirst {
        val dest = layout.buildDirectory.dir("installer").get().asFile
        dest.mkdirs()
        val input = jpackageInput.get().asFile
        val jarName = input.listFiles()?.firstOrNull { it.extension == "jar" }?.name
            ?: throw GradleException("fat jar not found in $input")
        commandLine(
            "jpackage",
            "--type", "exe",
            "--name", "quiz-renderer-java",
            "--app-version", version.toString(),
            "--input", input.absolutePath,
            "--main-jar", jarName,
            "--main-class", application.mainClass.get(),
            "--dest", dest.absolutePath,
            "--win-dir-chooser",
            "--win-menu",
            "--win-shortcut",
            "--win-console"
        )
    }
}
