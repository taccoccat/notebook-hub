package com.notebookhub.noteapi;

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
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class NoteApiIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    TestRestTemplate rest;

    @Autowired
    NoteRepository noteRepository;

    UUID ownerId;

    @BeforeEach
    void setUp() {
        noteRepository.deleteAll();
        ownerId = UUID.randomUUID();
    }

    @Test
    void crud_lifecycle() {
        CreateNoteRequest create = new CreateNoteRequest(
                "first note",
                "body",
                com.notebookhub.noteapi.domain.NoteType.NOTE,
                null,
                Set.of("java", "spring")
        );

        ResponseEntity<NoteResponse> created = rest.exchange(
                "/api/v1/notes",
                HttpMethod.POST,
                jsonEntity(create),
                NoteResponse.class
        );
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(created.getBody()).isNotNull();
        UUID id = created.getBody().id();
        assertThat(created.getBody().tags()).containsExactlyInAnyOrder("java", "spring");
        assertThat(created.getHeaders().getLocation()).isNotNull();

        ResponseEntity<NoteResponse> fetched = rest.exchange(
                "/api/v1/notes/" + id,
                HttpMethod.GET,
                userHeader(),
                NoteResponse.class
        );
        assertThat(fetched.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(fetched.getBody().title()).isEqualTo("first note");

        UpdateNoteRequest update = new UpdateNoteRequest(
                "renamed",
                "body v2",
                com.notebookhub.noteapi.domain.NoteType.HIGHLIGHT,
                "https://example.com",
                Set.of("kafka")
        );
        ResponseEntity<NoteResponse> updated = rest.exchange(
                "/api/v1/notes/" + id,
                HttpMethod.PUT,
                jsonEntity(update),
                NoteResponse.class
        );
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody().title()).isEqualTo("renamed");
        assertThat(updated.getBody().tags()).containsExactlyInAnyOrder("kafka");
        assertThat(updated.getBody().type()).isEqualTo(com.notebookhub.noteapi.domain.NoteType.HIGHLIGHT);

        ResponseEntity<Map<String, Object>> page = rest.exchange(
                "/api/v1/notes?q=renamed",
                HttpMethod.GET,
                userHeader(),
                new ParameterizedTypeReference<>() {}
        );
        assertThat(page.getStatusCode()).isEqualTo(HttpStatus.OK);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> content = (List<Map<String, Object>>) page.getBody().get("content");
        assertThat(content).hasSize(1);
        assertThat(content.get(0).get("title")).isEqualTo("renamed");

        ResponseEntity<Void> deleted = rest.exchange(
                "/api/v1/notes/" + id,
                HttpMethod.DELETE,
                userHeader(),
                Void.class
        );
        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<ProblemDetail> afterDelete = rest.exchange(
                "/api/v1/notes/" + id,
                HttpMethod.GET,
                userHeader(),
                ProblemDetail.class
        );
        assertThat(afterDelete.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void get_returns_404_problem_detail_for_other_owner() {
        CreateNoteRequest create = new CreateNoteRequest(
                "owned",
                "x",
                com.notebookhub.noteapi.domain.NoteType.NOTE,
                null,
                null
        );
        UUID id = rest.exchange(
                "/api/v1/notes",
                HttpMethod.POST,
                jsonEntity(create),
                NoteResponse.class
        ).getBody().id();

        UUID intruder = UUID.randomUUID();
        HttpHeaders headers = new HttpHeaders();
        headers.add("X-User-Id", intruder.toString());

        ResponseEntity<ProblemDetail> response = rest.exchange(
                "/api/v1/notes/" + id,
                HttpMethod.GET,
                new HttpEntity<>(headers),
                ProblemDetail.class
        );
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        ProblemDetail body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.getTitle()).isEqualTo("Note not found");
        assertThat(body.getProperties()).containsEntry("noteId", id.toString());
    }

    @Test
    void create_returns_400_problem_detail_when_title_blank() {
        CreateNoteRequest create = new CreateNoteRequest(
                "",
                "x",
                com.notebookhub.noteapi.domain.NoteType.NOTE,
                null,
                null
        );

        ResponseEntity<ProblemDetail> response = rest.exchange(
                "/api/v1/notes",
                HttpMethod.POST,
                jsonEntity(create),
                ProblemDetail.class
        );
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        ProblemDetail body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.getTitle()).isEqualTo("Validation failed");
        assertThat(body.getProperties()).containsKey("errors");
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
