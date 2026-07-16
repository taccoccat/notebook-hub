package com.notebookhub.noteapi.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.notebookhub.noteapi.dto.NoteResponse;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;

import java.time.Duration;

@Configuration
@EnableCaching
public class CacheConfig implements CachingConfigurer {

    public static final String NOTE_CACHE = com.notebookhub.common.cache.CacheKeys.NOTE_CACHE;

    private static final Logger log = LoggerFactory.getLogger(CacheConfig.class);

    private final MeterRegistry meterRegistry;

    public CacheConfig(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    @Bean
    public RedisCacheManager cacheManager(RedisConnectionFactory connectionFactory) {
        ObjectMapper mapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        RedisCacheConfiguration noteCacheConfig = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(Duration.ofMinutes(5))
                .disableCachingNullValues()
                .serializeValuesWith(SerializationPair.fromSerializer(
                        new Jackson2JsonRedisSerializer<>(mapper, NoteResponse.class)));

        return RedisCacheManager.builder(connectionFactory)
                .withCacheConfiguration(NOTE_CACHE, noteCacheConfig)
                // 커밋 전에 evict가 실행되면 동시 조회가 옛 값을 다시 캐싱하는 레이스가 생김 —
                // 캐시 조작을 트랜잭션 after-commit으로 미룸
                .transactionAware()
                // hit/miss 집계 활성화 → Micrometer가 cache_gets_total{result=hit|miss} 자동 노출
                .enableStatistics()
                .build();
    }

    // Redis 장애는 캐시 미스로 강등하고 DB로 폴백 — 캐시가 죽어도 API는 살아야 함.
    // op 태그(get/put/evict/clear)는 4종 고정이라 카디널리티 안전.
    // cache_gets 자동 미스와 달리, 이 counter는 "Redis 장애로 강등된 미스"를 구분해 잡는다.
    @Override
    public CacheErrorHandler errorHandler() {
        return new CacheErrorHandler() {
            @Override
            public void handleCacheGetError(RuntimeException e, Cache cache, Object key) {
                meterRegistry.counter("cache.error", "op", "get").increment();
                log.warn("cache GET failed, falling back to loader. cache={} key={}", cache.getName(), key, e);
            }

            @Override
            public void handleCachePutError(RuntimeException e, Cache cache, Object key, Object value) {
                meterRegistry.counter("cache.error", "op", "put").increment();
                log.warn("cache PUT failed, skipping. cache={} key={}", cache.getName(), key, e);
            }

            @Override
            public void handleCacheEvictError(RuntimeException e, Cache cache, Object key) {
                meterRegistry.counter("cache.error", "op", "evict").increment();
                // evict 실패는 stale 데이터가 TTL까지 남는다는 뜻 — put/get보다 심각해서 error 레벨
                log.error("cache EVICT failed, stale entry may remain until TTL. cache={} key={}",
                        cache.getName(), key, e);
            }

            @Override
            public void handleCacheClearError(RuntimeException e, Cache cache) {
                meterRegistry.counter("cache.error", "op", "clear").increment();
                log.error("cache CLEAR failed. cache={}", cache.getName(), e);
            }
        };
    }
}
