package com.notebookhub.common.cache;

import java.util.UUID;

/**
 * note-api의 Spring Cache 키 포맷을 서비스 간에 공유.
 * enrich-worker가 note-api의 캐시를 직접 무효화하는 결합이 존재하므로,
 * 포맷이 갈라지면 무효화가 조용히 실패한다 — 한 곳에서만 정의할 것.
 */
public final class CacheKeys {

    /** note-api RedisCacheManager의 캐시 이름 */
    public static final String NOTE_CACHE = "note";

    private CacheKeys() {
    }

    /**
     * Spring RedisCache의 실제 Redis 키: {@code <cacheName>::<ownerId>:<noteId>}.
     * note-api의 @Cacheable key SpEL("#ownerId + ':' + #id")과 반드시 일치해야 한다.
     */
    public static String noteEntry(UUID ownerId, UUID noteId) {
        return NOTE_CACHE + "::" + ownerId + ":" + noteId;
    }
}
