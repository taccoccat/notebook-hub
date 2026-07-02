package com.notebookhub.enrichworker;

import com.notebookhub.common.cache.CacheKeys;
import com.notebookhub.common.event.NoteCreatedEvent;
import com.notebookhub.common.event.NoteEvent;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.support.serializer.JsonDeserializer;
import org.springframework.kafka.support.serializer.JsonSerializer;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers
class EnrichWorkerKafkaIntegrationTest {

    private static final String TOPIC = "note.events";
    private static final String DLQ = "note.events.dlq";

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withInitScript("notes-schema.sql");

    @Container
    static KafkaContainer kafka = new KafkaContainer(DockerImageName.parse("apache/kafka:3.8.0"));

    @Container
    @ServiceConnection
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void kafkaProps(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
    }

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    StringRedisTemplate redisTemplate;

    Producer<String, NoteEvent> testProducer;
    Consumer<String, NoteEvent> dlqConsumer;

    @BeforeEach
    void setUp() {
        jdbc.update("TRUNCATE enrich_worker.processed_events");
        jdbc.update("TRUNCATE public.notes CASCADE");
        testProducer = buildProducer();
        dlqConsumer = buildConsumer("dlq-verifier-" + UUID.randomUUID(), DLQ);
    }

    @AfterEach
    void tearDown() {
        if (testProducer != null) testProducer.close();
        if (dlqConsumer != null) dlqConsumer.close();
    }

    @Test
    void consumer_processes_event_and_records_in_processed_events() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID noteId = UUID.randomUUID();
        NoteCreatedEvent event = new NoteCreatedEvent(
                eventId, noteId, UUID.randomUUID(), "hello", Instant.now());

        testProducer.send(new ProducerRecord<>(TOPIC, noteId.toString(), event)).get();

        Awaitility.await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM enrich_worker.processed_events WHERE event_id = ?",
                    Integer.class, eventId);
            assertThat(count).isEqualTo(1);
        });
    }

    @Test
    void created_event_enriches_note_with_tags_summary_and_status() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID noteId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO public.notes
                    (id, owner_id, title, content, type, enrichment_status, created_at, updated_at)
                VALUES (?, ?, ?, ?, 'NOTE', 'PENDING', NOW(), NOW())
                """, noteId, ownerId, "kafka study note",
                "Kafka consumer groups rebalance when membership changes. "
                        + "Kafka partitions preserve ordering per key. "
                        + "Idempotent consumer prevents duplicate processing. "
                        + "This fourth sentence must not appear in the summary.");
        jdbc.update("INSERT INTO public.note_tags (note_id, tag) VALUES (?, 'user-tag')", noteId);

        // note-api가 캐싱해둔 stale 엔트리를 흉내 — enrichment 후 evict돼야 함
        String cacheKey = CacheKeys.noteEntry(ownerId, noteId);
        redisTemplate.opsForValue().set(cacheKey, "stale-cached-note");

        testProducer.send(new ProducerRecord<>(TOPIC, noteId.toString(),
                new NoteCreatedEvent(eventId, noteId, ownerId, "kafka study note", Instant.now()))).get();

        Awaitility.await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            String status = jdbc.queryForObject(
                    "SELECT enrichment_status FROM public.notes WHERE id = ?", String.class, noteId);
            assertThat(status).isEqualTo("COMPLETED");
        });

        String summary = jdbc.queryForObject(
                "SELECT summary FROM public.notes WHERE id = ?", String.class, noteId);
        assertThat(summary)
                .contains("Kafka consumer groups rebalance")
                .doesNotContain("fourth sentence");

        List<String> tags = jdbc.queryForList(
                "SELECT tag FROM public.note_tags WHERE note_id = ?", String.class, noteId);
        assertThat(tags).contains("kafka");
        assertThat(tags).as("user tags must survive enrichment (union, not overwrite)")
                .contains("user-tag");

        Awaitility.await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(redisTemplate.hasKey(cacheKey))
                        .as("note-api cache entry must be evicted after enrichment")
                        .isFalse());
    }

    @Test
    void duplicate_event_is_recorded_only_once() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID noteId = UUID.randomUUID();
        NoteCreatedEvent event = new NoteCreatedEvent(
                eventId, noteId, UUID.randomUUID(), "dup", Instant.now());

        testProducer.send(new ProducerRecord<>(TOPIC, noteId.toString(), event)).get();
        testProducer.send(new ProducerRecord<>(TOPIC, noteId.toString(), event)).get();

        Awaitility.await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM enrich_worker.processed_events WHERE event_id = ?",
                    Integer.class, eventId);
            assertThat(count).isEqualTo(1);
        });

        Thread.sleep(2000);
        Integer finalCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM enrich_worker.processed_events WHERE event_id = ?",
                Integer.class, eventId);
        assertThat(finalCount).isEqualTo(1);
    }

    @Test
    void failing_event_lands_in_dlq_after_retries() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID noteId = UUID.randomUUID();
        NoteCreatedEvent event = new NoteCreatedEvent(
                eventId, noteId, UUID.randomUUID(), "FAIL trigger", Instant.now());

        dlqConsumer.subscribe(List.of(DLQ));
        dlqConsumer.poll(Duration.ofMillis(200));

        testProducer.send(new ProducerRecord<>(TOPIC, noteId.toString(), event)).get();

        var records = KafkaTestUtils.getRecords(dlqConsumer, Duration.ofSeconds(30), 1);
        assertThat(records.count()).isGreaterThan(0);
        NoteEvent dlqEvent = records.iterator().next().value();
        assertThat(dlqEvent).isInstanceOf(NoteCreatedEvent.class);
        assertThat(((NoteCreatedEvent) dlqEvent).eventId()).isEqualTo(eventId);

        Integer processedCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM enrich_worker.processed_events WHERE event_id = ?",
                Integer.class, eventId);
        assertThat(processedCount)
                .as("failing event must not be marked as processed")
                .isEqualTo(0);
    }

    private Producer<String, NoteEvent> buildProducer() {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);
        props.put(JsonSerializer.ADD_TYPE_INFO_HEADERS, false);
        return new KafkaProducer<>(props);
    }

    private Consumer<String, NoteEvent> buildConsumer(String group, String topic) {
        Map<String, Object> props = new HashMap<>(KafkaTestUtils.consumerProps(
                kafka.getBootstrapServers(), group, "true"));
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, JsonDeserializer.class);
        props.put(JsonDeserializer.TRUSTED_PACKAGES, "com.notebookhub.common.event");
        props.put(JsonDeserializer.VALUE_DEFAULT_TYPE, NoteEvent.class.getName());
        props.put(JsonDeserializer.USE_TYPE_INFO_HEADERS, false);
        return new org.apache.kafka.clients.consumer.KafkaConsumer<>(props);
    }
}
