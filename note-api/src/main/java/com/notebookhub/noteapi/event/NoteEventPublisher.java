package com.notebookhub.noteapi.event;

import com.notebookhub.common.event.NoteCreatedEvent;
import com.notebookhub.common.event.NoteDeletedEvent;
import com.notebookhub.common.event.NoteEvent;
import com.notebookhub.common.event.NoteUpdatedEvent;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.concurrent.CompletableFuture;

@Component
public class NoteEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(NoteEventPublisher.class);

    private final KafkaTemplate<String, NoteEvent> kafkaTemplate;
    private final String topic;
    private final MeterRegistry meterRegistry;

    public NoteEventPublisher(
            KafkaTemplate<String, NoteEvent> kafkaTemplate,
            @Value("${notebook.kafka.topics.note-events}") String topic,
            MeterRegistry meterRegistry) {
        this.kafkaTemplate = kafkaTemplate;
        this.topic = topic;
        this.meterRegistry = meterRegistry;
    }

    // 이벤트 타입명 — 메트릭 태그로 안전(sealed 3종 고정)
    private static String typeOf(NoteEvent event) {
        return switch (event) {
            case NoteCreatedEvent c -> "NoteCreated";
            case NoteUpdatedEvent u -> "NoteUpdated";
            case NoteDeletedEvent d -> "NoteDeleted";
        };
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publish(NoteEvent event) {
        String key = event.noteId().toString();
        CompletableFuture<?> future = kafkaTemplate.send(topic, key, event);
        String type = typeOf(event);
        future.whenComplete((result, ex) -> {
            // result 2종 × type 3종 = 최대 6 시계열. 발행 실패는 이벤트 유실 신호(outbox 미도입 한계).
            meterRegistry.counter("kafka.publish",
                    "result", ex != null ? "failure" : "success",
                    "type", type).increment();
            if (ex != null) {
                log.error("Kafka publish failed eventId={} noteId={} topic={}",
                        event.eventId(), event.noteId(), topic, ex);
                return;
            }
            log.info("Kafka publish ok eventId={} noteId={} topic={}",
                    event.eventId(), event.noteId(), topic);
        });
    }
}
