plugins {
    kotlin("jvm") version "2.5.0"
    kotlin("plugin.serialization") version "2.5.0"
    application
}

group = "dev.dukecvar.prosite"
version = "0.1.0"

repositories {
    mavenCentral()
}

val ktorVersion = "3.6.2"

dependencies {
    implementation("io.ktor:ktor-server-core:$ktorVersion")
    implementation("io.ktor:ktor-server-netty:$ktorVersion")
    implementation("io.ktor:ktor-server-content-negotiation:$ktorVersion")
    implementation("io.ktor:ktor-server-status-pages:$ktorVersion")
    implementation("io.ktor:ktor-server-auto-head-response:$ktorVersion")
    implementation("io.github.smiley4:ktor-openapi:5.7.0")
    implementation("io.github.smiley4:schema-kenerator-core:2.7.2")
    implementation("io.github.smiley4:schema-kenerator-swagger:2.7.2")
    implementation("io.github.smiley4:schema-kenerator-serialization:2.7.2")
    implementation("io.ktor:ktor-serialization-kotlinx-json:$ktorVersion")
    implementation("io.ktor:ktor-client-core:$ktorVersion")
    implementation("io.ktor:ktor-client-cio:$ktorVersion")
    implementation("org.jetbrains.exposed:exposed-core:1.6.1")
    implementation("org.jetbrains.exposed:exposed-jdbc:1.6.1")
    implementation("org.jetbrains.exposed:exposed-java-time:1.6.1")
    implementation("com.zaxxer:HikariCP:7.1.0")
    implementation("org.postgresql:postgresql:42.7.15")
    implementation("org.flywaydb:flyway-core:13.13.0")
    implementation("org.flywaydb:flyway-database-postgresql:13.13.0")
    implementation("org.commonmark:commonmark:0.33.0")
    implementation("ch.qos.logback:logback-classic:1.6.8")

    testImplementation("io.ktor:ktor-server-test-host:$ktorVersion")
    testImplementation("io.ktor:ktor-client-mock:$ktorVersion")
    testImplementation(kotlin("test"))
    testImplementation("org.testcontainers:testcontainers-postgresql:2.0.5")
}

kotlin {
    jvmToolchain(25)
}

application {
    mainClass.set("dev.dukecvar.prosite.MainKt")
}

tasks.test {
    useJUnitPlatform()
    // The OpenAPI snapshot test compares against this committed file, so changing it must rerun the tests.
    inputs.files("../frontend/src/api/openapi.json").optional()
}
