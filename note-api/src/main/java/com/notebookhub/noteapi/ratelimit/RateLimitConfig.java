package com.notebookhub.noteapi.ratelimit;

import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.redis.lettuce.cas.LettuceBasedProxyManager;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import org.springframework.boot.autoconfigure.data.redis.RedisConnectionDetails;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
@EnableConfigurationProperties(RateLimitProperties.class)
public class RateLimitConfig {

    // 캐시(LettuceConnectionFactory)와 별도 클라이언트 — bucket4j는 Lettuce native API가 필요.
    // Spring의 ConnectionFactory에서 native client를 꺼내는 건 내부 구현 의존이라 지양.
    // RedisProperties가 아니라 RedisConnectionDetails를 읽어야
    // Testcontainers @ServiceConnection이 주입하는 연결 정보를 따라간다.
    @Bean(destroyMethod = "shutdown")
    public RedisClient rateLimitRedisClient(RedisConnectionDetails connectionDetails) {
        RedisConnectionDetails.Standalone standalone = connectionDetails.getStandalone();
        return RedisClient.create(RedisURI.builder()
                .withHost(standalone.getHost())
                .withPort(standalone.getPort())
                .withTimeout(Duration.ofMillis(500))
                .build());
    }

    @Bean
    public LettuceBasedProxyManager<byte[]> rateLimitProxyManager(RedisClient rateLimitRedisClient) {
        return LettuceBasedProxyManager.builderFor(rateLimitRedisClient)
                // 유휴 버킷이 Redis에 무한히 쌓이지 않도록, 가득 찰 때까지 걸리는 시간 기준 TTL
                .withExpirationStrategy(
                        ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(Duration.ofMinutes(2)))
                .build();
    }
}
