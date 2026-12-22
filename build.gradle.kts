import com.github.jengelman.gradle.plugins.shadow.transformers.ManifestResourceTransformer

buildscript {
    repositories {
        mavenCentral()
    }
    dependencies {
        // Flyway 10 loads database types from the buildscript classloader. The
        // plugin itself only brings flyway-core, so the PostgreSQL module must be
        // visible here or flywayMigrate fails with "No database found to handle".
        classpath("org.flywaydb:flyway-database-postgresql:10.22.0")
    }
}

plugins {
    kotlin("jvm") version "2.3.20"
    // Must match the Kotlin compiler version exactly.
    kotlin("plugin.serialization") version "2.3.20"
    application
    id("org.flywaydb.flyway") version "10.22.0"
    // Lab 10: self-contained executable JAR for the Docker image.
    id("com.gradleup.shadow") version "8.3.11"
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
    // Lab 10: the production logback.xml uses this encoder to emit one JSON object per line.
    implementation("ch.qos.logback:logback-classic:1.5.18")
    implementation("net.logstash.logback:logstash-logback-encoder:8.1")

    // Lab 10: Prometheus metrics and the /health endpoint.
    implementation("io.ktor:ktor-server-metrics-micrometer:3.4.4")
    implementation("io.micrometer:micrometer-registry-prometheus:1.16.2")

    // Ktor 3.4.4 is the newest release whose Kotlin metadata (stdlib 2.3.0) is
    // readable by the 2.3.20 compiler. 3.5.x and 3.6.x declare stdlib 2.3.21.
    implementation("io.ktor:ktor-server-core:3.4.4")
    implementation("io.ktor:ktor-server-netty:3.4.4")
    implementation("io.ktor:ktor-server-content-negotiation:3.4.4")
    implementation("io.ktor:ktor-server-status-pages:3.4.4")
    implementation("io.ktor:ktor-server-auth:3.4.4")
    implementation("io.ktor:ktor-server-auth-jwt:3.4.4")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.4.4")
    // Lab 8: BCrypt password hashes. The V8 seed uses the same algorithm.
    implementation("at.favre.lib:bcrypt:0.10.2")
    // Exactly the version built with Kotlin 2.3.20; 1.12+ needs stdlib 2.4.10.
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")

    testImplementation(kotlin("test"))
    testImplementation("com.tngtech.archunit:archunit-junit5:1.5.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")

    // Lab 9: HTTP-level tests and a disposable PostgreSQL for integration tests.
    testImplementation("io.ktor:ktor-server-test-host:3.4.4")
    testImplementation("org.testcontainers:testcontainers:1.21.4")
    testImplementation("org.testcontainers:postgresql:1.21.4")
    testImplementation("org.testcontainers:junit-jupiter:1.21.4")
    // Flyway 10 in the test runtime: the Gradle plugin classpath is not visible here.
    testImplementation("org.flywaydb:flyway-core:10.22.0")
    testImplementation("org.flywaydb:flyway-database-postgresql:10.22.0")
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
    // `gradlew run` and installDist stay on the Laboratory 1 checklist.
    mainClass.set("com.example.MainKt")
}

// Laboratory 2 entry point. `run` stays on Lab 1's checklist.
tasks.register<JavaExec>("lab2") {
    group = "application"
    description = "Runs the Laboratory 2 script: DSL CRUD, joins, DAO, validation, rollback."
    mainClass.set("com.example.lab2.Lab2ScriptKt")
    classpath = sourceSets["main"].runtimeClasspath
}

// Lab 10: build/libs/app.jar is the fat JAR the Dockerfile copies into the runtime image.
// The JAR starts the Ktor API even though `application.mainClass` stays on Lab 1.
tasks.shadowJar {
    archiveFileName.set("app.jar")
    mergeServiceFiles()
    // Application plugin's Main-Class (com.example.MainKt) is inherited by the
    // shadow task; this transformer writes the API entry point into the final
    // MANIFEST.MF so `java -jar app.jar` starts Ktor.
    transform(ManifestResourceTransformer::class.java) {
        mainClass = "com.example.api.ApplicationKt"
    }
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

// Laboratory 7: Flyway runs against the canonical dev database by default.
// Override per invocation with -PflywayUrl / -PflywayUser, or the FLYWAY_* /
// DB_* environment variables. The default is corporate_dev, never the test DB.
val flywayUrl = (findProperty("flywayUrl") as String?)
    ?: System.getenv("FLYWAY_URL")
    ?: System.getenv("DB_URL")
    ?: "jdbc:postgresql://localhost:5434/corporate_dev"
val flywayUser = (findProperty("flywayUser") as String?)
    ?: System.getenv("FLYWAY_USER")
    ?: System.getenv("DB_USER")
    ?: "gigaide"
val flywayPassword = (findProperty("flywayPassword") as String?)
    ?: System.getenv("FLYWAY_PASSWORD")
    ?: System.getenv("DB_PASSWORD")
    ?: ""

flyway {
    url = flywayUrl
    user = flywayUser
    password = flywayPassword
    // The deliverable is a top-level db/migration directory, not resources.
    locations = arrayOf("filesystem:${projectDir}/db/migration")
}
