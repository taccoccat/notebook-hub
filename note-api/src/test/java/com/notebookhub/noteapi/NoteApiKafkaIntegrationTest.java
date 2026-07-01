package com.notebookhub.noteapi;

import com.notebookhub.common.event.NoteCreatedEvent;
import com.notebookhub.common.event.NoteDeletedEvent;
import com.notebookhub.common.event.NoteEvent;
import com.notebookhub.common.event.NoteUpdatedEvent;
import com.notebookhub.noteapi.dto.CreateNoteRequest;
import com.notebookhub.noteapi.dto.NoteResponse;
import com.notebookhub.noteapi.dto.UpdateNoteRequest;
import com.notebookhub.noteapi.repository.NoteRepository;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.support.serializer.JsonDeserializer;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class NoteApiKafkaIntegrationTest {

    private static final String TOPIC = "note.events";

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    static KafkaContainer kafka = new KafkaContainer(DockerImageName.parse("apache/kafka:3.8.0"));

    @DynamicPropertySource
    static void kafkaProps(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
    }

    @Autowired
    TestRestTemplate rest;

    @Autowired
    NoteRepository noteRepository;

    UUID ownerId;
    Consumer<String, NoteEvent> testConsumer;

    @BeforeEach
    void setUp() {
        noteRepository.deleteAll();
        ownerId = UUID.randomUUID();
        testConsumer = buildConsumer();
        testConsumer.subscribe(java.util.List.of(TOPIC));
        testConsumer.poll(Duration.ofMillis(500));
    }

    @AfterEach
    void tearDown() {
        if (testConsumer != null) {
            testConsumer.close();
        }
    }

    @Test
    void note_create_publishes_note_created_event() {
        CreateNoteRequest req = new CreateNoteRequest(
                "kafka integration test",
                "body",
                com.notebookhub.noteapi.domain.NoteType.NOTE,
                null,
                Set.of("kafka")
        );

        ResponseEntity<NoteResponse> created = rest.exchange(
                "/api/v1/notes", HttpMethod.POST, jsonEntity(req), NoteResponse.class);
        UUID noteId = created.getBody().id();

        ConsumerRecord<String, NoteEvent> record = pollOne();
        assertThat(record.key()).isEqualTo(noteId.toString());
        assertThat(record.value()).isInstanceOf(NoteCreatedEvent.class);
        NoteCreatedEvent event = (NoteCreatedEvent) record.value();
        assertThat(event.noteId()).isEqualTo(noteId);
        assertThat(event.ownerId()).isEqualTo(ownerId);
        assertThat(event.title()).isEqualTo("kafka integration test");
    }

    @Test
    void note_update_and_delete_publish_matching_events() {
        UUID noteId = createNote("initial");

        pollOne(); // discard NoteCreated

        UpdateNoteRequest update = new UpdateNoteRequest(
                "renamed", "body v2",
                com.notebookhub.noteapi.domain.NoteType.HIGHLIGHT,
                null, Set.of("kafka"));
        rest.exchange("/api/v1/notes/" + noteId, HttpMethod.PUT,
                jsonEntity(update), NoteResponse.class);

        rest.exchange("/api/v1/notes/" + noteId, HttpMethod.DELETE,
                userHeader(), Void.class);

        NoteEvent updated = pollOne().value();
        assertThat(updated).isInstanceOf(NoteUpdatedEvent.class);
        assertThat(((NoteUpdatedEvent) updated).title()).isEqualTo("renamed");

        NoteEvent deleted = pollOne().value();
        assertThat(deleted).isInstanceOf(NoteDeletedEvent.class);
        assertThat(((NoteDeletedEvent) deleted).noteId()).isEqualTo(noteId);
    }

    @Test
    void validation_failure_does_not_publish_event() {
        CreateNoteRequest bad = new CreateNoteRequest(
                "", "x",
                com.notebookhub.noteapi.domain.NoteType.NOTE,
                null, null);
        ResponseEntity<ProblemDetail> response = rest.exchange(
                "/api/v1/notes", HttpMethod.POST, jsonEntity(bad), ProblemDetail.class);
        assertThat(response.getStatusCode().is4xxClientError()).isTrue();

        var records = testConsumer.poll(Duration.ofSeconds(2));
        assertThat(records.isEmpty())
                .as("validation failure must not publish any event")
                .isTrue();
    }

    private UUID createNote(String title) {
        CreateNoteRequest req = new CreateNoteRequest(
                title, "body",
                com.notebookhub.noteapi.domain.NoteType.NOTE,
                null, null);
        return rest.exchange("/api/v1/notes", HttpMethod.POST,
                jsonEntity(req), NoteResponse.class).getBody().id();
    }

    private ConsumerRecord<String, NoteEvent> pollOne() {
        var records = KafkaTestUtils.getRecords(testConsumer, Duration.ofSeconds(10), 1);
        assertThat(records.count()).isGreaterThan(0);
        Iterator<ConsumerRecord<String, NoteEvent>> it = records.iterator();
        return it.next();
    }

    private Consumer<String, NoteEvent> buildConsumer() {
        Map<String, Object> props = new HashMap<>(KafkaTestUtils.consumerProps(
                kafka.getBootstrapServers(),
                "test-verifier-" + UUID.randomUUID(),
                "true"));
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, JsonDeserializer.class);
        props.put(JsonDeserializer.TRUSTED_PACKAGES, "com.notebookhub.common.event");
        props.put(JsonDeserializer.VALUE_DEFAULT_TYPE, NoteEvent.class.getName());
        props.put(JsonDeserializer.USE_TYPE_INFO_HEADERS, false);
        return new org.apache.kafka.clients.consumer.KafkaConsumer<>(props);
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
