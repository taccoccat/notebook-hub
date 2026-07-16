plugins {
    id("org.springframework.boot")
}

extra["testcontainers.version"] = "1.21.4"

dependencies {
    implementation(project(":common"))

    implementation("org.springframework.boot:spring-boot-starter")
    // worker지만 actuator/prometheus를 HTTP로 노출하려면 웹 서버 필요 (Prometheus pull 모델).
    // Pushgateway는 상주 워커엔 안티패턴이라 web starter가 정석.
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("io.micrometer:micrometer-registry-prometheus")  // Boot BOM이 버전 관리
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.kafka:spring-kafka")
    implementation("org.springframework.boot:spring-boot-starter-data-redis")

    implementation("org.flywaydb:flyway-core")
    implementation("org.flywaydb:flyway-database-postgresql")

    // Loki 직접 push appender. Boot BOM 미관리라 버전 명시 필수 (logback 1.5.x 호환)
    implementation("com.github.loki4j:loki-logback-appender:1.5.2")

    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.springframework.kafka:spring-kafka-test")
    testImplementation("org.testcontainers:junit-jupiter")
    testImplementation("org.testcontainers:postgresql")
    testImplementation("org.testcontainers:kafka")
    testImplementation("org.awaitility:awaitility")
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
