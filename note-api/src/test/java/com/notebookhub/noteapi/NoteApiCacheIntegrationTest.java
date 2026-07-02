package com.notebookhub.noteapi;

import com.notebookhub.common.cache.CacheKeys;
import com.notebookhub.noteapi.domain.NoteType;
import com.notebookhub.noteapi.dto.CreateNoteRequest;
import com.notebookhub.noteapi.dto.NoteResponse;
import com.notebookhub.noteapi.dto.UpdateNoteRequest;
import com.notebookhub.noteapi.repository.NoteRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class NoteApiCacheIntegrationTest {

    private static final int RATE_LIMIT_CAPACITY = 50;

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    @ServiceConnection
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void rateLimitProps(DynamicPropertyRegistry registry) {
        registry.add("notebook.rate-limit.capacity", () -> RATE_LIMIT_CAPACITY);
        registry.add("notebook.rate-limit.period", () -> "1m");
    }

    @Autowired
    TestRestTemplate rest;

    @Autowired
    NoteRepository noteRepository;

    @Autowired
    StringRedisTemplate redisTemplate;

    UUID ownerId;

    @BeforeEach
    void setUp() {
        ownerId = UUID.randomUUID();
    }

    @Test
    void second_read_is_served_from_cache_even_if_db_row_is_gone() {
        UUID id = createNote("cached note");

        // 1차 GET: 미스 → DB 조회 → 캐시 적재
        assertThat(getNote(id).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(cacheKeyExists(id)).isTrue();

        // 캐시 evict 없이 DB 행만 직접 제거 — 이후 200이면 DB를 안 탔다는 뜻
        noteRepository.deleteById(id);

        ResponseEntity<NoteResponse> fromCache = getNote(id);
        assertThat(fromCache.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(fromCache.getBody().title()).isEqualTo("cached note");
    }

    @Test
    void update_evicts_cache_and_next_read_sees_new_value() {
        UUID id = createNote("before");
        getNote(id);
        assertThat(cacheKeyExists(id)).isTrue();

        ResponseEntity<NoteResponse> updated = rest.exchange(
                "/api/v1/notes/" + id, HttpMethod.PUT,
                jsonEntity(new UpdateNoteRequest("after", "x", NoteType.NOTE, null, Set.of())),
                NoteResponse.class);
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(cacheKeyExists(id)).as("update must evict the cache entry").isFalse();

        assertThat(getNote(id).getBody().title()).isEqualTo("after");
    }

    @Test
    void delete_evicts_cache() {
        UUID id = createNote("to delete");
        getNote(id);
        assertThat(cacheKeyExists(id)).isTrue();

        rest.exchange("/api/v1/notes/" + id, HttpMethod.DELETE, userHeader(), Void.class);

        assertThat(cacheKeyExists(id)).isFalse();
        ResponseEntity<ProblemDetail> afterDelete = rest.exchange(
                "/api/v1/notes/" + id, HttpMethod.GET, userHeader(), ProblemDetail.class);
        assertThat(afterDelete.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void interleaved_write_then_read_always_returns_latest_value() {
        UUID id = createNote("v0");
        for (int i = 1; i <= 10; i++) {
            String title = "v" + i;
            rest.exchange("/api/v1/notes/" + id, HttpMethod.PUT,
                    jsonEntity(new UpdateNoteRequest(title, "x", NoteType.NOTE, null, Set.of())),
                    NoteResponse.class);
            assertThat(getNote(id).getBody().title())
                    .as("read-your-write must hold on iteration " + i)
                    .isEqualTo(title);
        }
    }

    @Test
    void cached_entry_does_not_leak_to_other_owner() {
        UUID id = createNote("private");
        getNote(id);
        assertThat(cacheKeyExists(id)).isTrue();

        HttpHeaders headers = new HttpHeaders();
        headers.add("X-User-Id", UUID.randomUUID().toString());
        ResponseEntity<ProblemDetail> intruder = rest.exchange(
                "/api/v1/notes/" + id, HttpMethod.GET,
                new HttpEntity<>(headers), ProblemDetail.class);

        assertThat(intruder.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void requests_beyond_capacity_get_429_with_retry_after() {
        UUID id = createNote("rate limited");

        ResponseEntity<ProblemDetail> last = null;
        for (int i = 0; i < RATE_LIMIT_CAPACITY + 1; i++) {
            last = rest.exchange("/api/v1/notes/" + id, HttpMethod.GET,
                    userHeader(), ProblemDetail.class);
        }

        assertThat(last.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(last.getHeaders().getFirst("Retry-After")).isNotNull();
        assertThat(last.getBody().getTitle()).isEqualTo("Too many requests");
    }

    private UUID createNote(String title) {
        ResponseEntity<NoteResponse> created = rest.exchange(
                "/api/v1/notes", HttpMethod.POST,
                jsonEntity(new CreateNoteRequest(title, "content", NoteType.NOTE, null, null)),
                NoteResponse.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody().id();
    }

    private ResponseEntity<NoteResponse> getNote(UUID id) {
        return rest.exchange("/api/v1/notes/" + id, HttpMethod.GET, userHeader(), NoteResponse.class);
    }

    private boolean cacheKeyExists(UUID id) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(CacheKeys.noteEntry(ownerId, id)));
    }

    private <T> HttpEntity<T> jsonEntity(T body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.add("X-User-Id", ownerId.toString());
        return new HttpEntity<>(body, headers);
    }

    private HttpEntity<Void> userHeader() {
        HttpHeaders headers = new HttpHeaders();
        headers.add("X-User-Id", ownerId.toString());
        return new HttpEntity<>(headers);
    }
}
