plugins {
    id("org.springframework.boot")
}

extra["testcontainers.version"] = "1.21.4"

dependencies {
    implementation(project(":common"))

    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("io.micrometer:micrometer-registry-prometheus")  // Boot BOM이 버전 관리
    implementation("org.springframework.boot:spring-boot-starter-security")

    implementation("org.springframework.kafka:spring-kafka")

    implementation("org.springframework.boot:spring-boot-starter-data-redis")
    implementation("org.springframework.boot:spring-boot-starter-cache")
    implementation("com.bucket4j:bucket4j-redis:8.10.1")

    implementation("org.flywaydb:flyway-core")
    implementation("org.flywaydb:flyway-database-postgresql")

    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:2.6.0")

    // Loki 직접 push appender. Boot BOM 미관리라 버전 명시 필수 (logback 1.5.x 호환)
    implementation("com.github.loki4j:loki-logback-appender:1.5.2")

    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:junit-jupiter")
    testImplementation("org.testcontainers:postgresql")
    testImplementation("org.testcontainers:kafka")
    testImplementation("org.springframework.kafka:spring-kafka-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test> {
    val home = System.getProperty("user.home")
    val colimaSock = file("$home/.colima/default/docker.sock")
    val dockerDesktopRawSock = file("$home/Library/Containers/com.docker.docker/Data/docker.raw.sock")
    val sock = when {
        colimaSock.exists() -> colimaSock
        dockerDesktopRawSock.exists() -> dockerDesktopRawSock
        else -> null
    }
    if (sock != null) {
        environment("DOCKER_HOST", "unix://${sock.absolutePath}")
        environment("TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE", "/var/run/docker.sock")
    }
}
