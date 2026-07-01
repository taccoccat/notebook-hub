package com.notebookhub.enrichworker.consumer;

import com.notebookhub.common.event.NoteCreatedEvent;
import com.notebookhub.common.event.NoteDeletedEvent;
import com.notebookhub.common.event.NoteEvent;
import com.notebookhub.common.event.NoteUpdatedEvent;
import com.notebookhub.enrichworker.idempotency.IdempotencyGuard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.DltStrategy;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.retry.annotation.Backoff;
import org.springframework.stereotype.Component;

@Component
public class NoteEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(NoteEventConsumer.class);

    private final IdempotencyGuard guard;

    public NoteEventConsumer(IdempotencyGuard guard) {
        this.guard = guard;
    }

    @RetryableTopic(
            attempts = "3",
            backoff = @Backoff(delay = 500, multiplier = 2.0),
            dltStrategy = DltStrategy.FAIL_ON_ERROR,
            dltTopicSuffix = ".dlq"
    )
    @KafkaListener(
            topics = "${notebook.kafka.topics.note-events}",
            groupId = "${notebook.kafka.consumer.group-id}"
    )
    public void handle(
            NoteEvent event,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            @Header(KafkaHeaders.OFFSET) long offset
    ) {
        String type = switch (event) {
            case NoteCreatedEvent c -> "NoteCreated";
            case NoteUpdatedEvent u -> "NoteUpdated";
            case NoteDeletedEvent d -> "NoteDeleted";
        };

        if (guard.alreadyProcessed(event.eventId())) {
            log.info("duplicate skipped eventId={} noteId={}", event.eventId(), event.noteId());
            return;
        }

        String kind = switch (event) {
            case NoteCreatedEvent c -> {
                if (c.title() != null && c.title().contains("FAIL")) {
                    throw new IllegalStateException("simulated processing failure for title=" + c.title());
                }
                yield "created title=" + c.title();
            }
            case NoteUpdatedEvent u -> "updated title=" + u.title();
            case NoteDeletedEvent d -> "deleted";
        };

        boolean marked = guard.markIfFirst(event.eventId(), type, event.noteId());
        if (!marked) {
            log.info("race-condition duplicate detected after processing eventId={}", event.eventId());
            return;
        }

        log.info("processed partition={} offset={} eventId={} noteId={} kind=[{}]",
                partition, offset, event.eventId(), event.noteId(), kind);
    }

    @DltHandler
    public void handleDlt(
            NoteEvent event,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            @Header(KafkaHeaders.OFFSET) long offset,
            @Header(KafkaHeaders.EXCEPTION_MESSAGE) String errorMessage
    ) {
        log.error("DLT partition={} offset={} eventId={} noteId={} error={}",
                partition, offset, event.eventId(), event.noteId(), errorMessage);
    }
}
