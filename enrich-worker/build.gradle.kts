plugins {
    id("org.springframework.boot")
}

extra["testcontainers.version"] = "1.21.4"

dependencies {
    implementation(project(":common"))

    implementation("org.springframework.boot:spring-boot-starter")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.kafka:spring-kafka")
    implementation("org.springframework.boot:spring-boot-starter-data-redis")

    implementation("org.flywaydb:flyway-core")
    implementation("org.flywaydb:flyway-database-postgresql")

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
