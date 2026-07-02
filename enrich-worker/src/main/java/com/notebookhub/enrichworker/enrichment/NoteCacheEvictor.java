package com.notebookhub.enrichworker.enrichment;

import com.notebookhub.common.cache.CacheKeys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * enrichment이 notes를 직접 UPDATE하므로 note-api의 Redis 캐시가 stale해진다.
 * 트레이드오프: TTL(5분)에만 의존 vs 직접 evict.
 * 직접 evict를 택하되 best-effort — 실패해도 TTL이 백스톱이므로 예외를 전파해
 * 컨슈머 재시도(이미 커밋된 DB 변경의 중복 처리)를 유발하지 않는다.
 */
@Component
public class NoteCacheEvictor {

    private static final Logger log = LoggerFactory.getLogger(NoteCacheEvictor.class);

    private final StringRedisTemplate redisTemplate;

    public NoteCacheEvictor(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public void evict(UUID ownerId, UUID noteId) {
        String key = CacheKeys.noteEntry(ownerId, noteId);
        try {
            Boolean deleted = redisTemplate.delete(key);
            log.debug("cache evict key={} deleted={}", key, deleted);
        } catch (RuntimeException e) {
            log.warn("cache evict failed, stale until TTL. key={}", key, e);
        }
    }
}
