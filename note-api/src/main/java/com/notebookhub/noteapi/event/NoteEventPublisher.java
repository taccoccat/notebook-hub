package com.notebookhub.noteapi.event;

import com.notebookhub.common.event.NoteEvent;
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

    public NoteEventPublisher(
            KafkaTemplate<String, NoteEvent> kafkaTemplate,
            @Value("${notebook.kafka.topics.note-events}") String topic) {
        this.kafkaTemplate = kafkaTemplate;
        this.topic = topic;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publish(NoteEvent event) {
        String key = event.noteId().toString();
        CompletableFuture<?> future = kafkaTemplate.send(topic, key, event);
        future.whenComplete((result, ex) -> {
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
