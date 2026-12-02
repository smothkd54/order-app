plugins {
    kotlin("jvm") version "2.3.20"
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

    testImplementation(kotlin("test"))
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
}
