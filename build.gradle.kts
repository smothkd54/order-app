plugins {
    kotlin("jvm") version "2.3.20"
    // Must match the Kotlin compiler version exactly.
    kotlin("plugin.serialization") version "2.3.20"
    application
}

group = "com.example"
version = "0.1.0"

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.jetbrains.exposed:exposed-core:1.0.0")
    implementation("org.jetbrains.exposed:exposed-dao:1.0.0")
    implementation("org.jetbrains.exposed:exposed-jdbc:1.0.0")
    implementation("org.jetbrains.exposed:exposed-java-time:1.0.0")
    implementation("org.postgresql:postgresql:42.7.4")
    implementation("com.zaxxer:HikariCP:6.2.1")

    // HikariCP logs through SLF4J; without a binding every run prints a warning.
    // Lab 10 replaces this with the JSON encoder configuration.
    implementation("ch.qos.logback:logback-classic:1.5.18")

    // Ktor 3.4.4 is the newest release whose Kotlin metadata (stdlib 2.3.0) is
    // readable by the 2.3.20 compiler. 3.5.x and 3.6.x declare stdlib 2.3.21.
    implementation("io.ktor:ktor-server-core:3.4.4")
    implementation("io.ktor:ktor-server-netty:3.4.4")
    implementation("io.ktor:ktor-server-content-negotiation:3.4.4")
    implementation("io.ktor:ktor-server-status-pages:3.4.4")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.4.4")
    // Exactly the version built with Kotlin 2.3.20; 1.12+ needs stdlib 2.4.10.
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")

    testImplementation(kotlin("test"))
    testImplementation("com.tngtech.archunit:archunit-junit5:1.5.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

application {
    mainClass.set("com.example.MainKt")
}

// Laboratory 2 entry point. `run` stays on Lab 1's checklist.
tasks.register<JavaExec>("lab2") {
    group = "application"
    description = "Runs the Laboratory 2 script: DSL CRUD, joins, DAO, validation, rollback."
    mainClass.set("com.example.lab2.Lab2ScriptKt")
    classpath = sourceSets["main"].runtimeClasspath
}

tasks.test {
    useJUnitPlatform()
    // Lab 5: keep HikariCP and Exposed output visible in the Gradle run so the
    // pool behaviour can be captured to logs/lab5-tests.txt.
    testLogging {
        showStandardStreams = true
        events("passed", "failed", "skipped")
    }
}
