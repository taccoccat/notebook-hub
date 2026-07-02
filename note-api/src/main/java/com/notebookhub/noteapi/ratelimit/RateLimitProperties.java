package com.notebookhub.noteapi.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "notebook.rate-limit")
public record RateLimitProperties(
        boolean enabled,
        long capacity,
        Duration period
) {
}
