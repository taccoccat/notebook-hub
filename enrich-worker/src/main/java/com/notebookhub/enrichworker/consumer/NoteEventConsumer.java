package com.notebookhub.enrichworker.consumer;

import com.notebookhub.common.event.NoteCreatedEvent;
import com.notebookhub.common.event.NoteDeletedEvent;
import com.notebookhub.common.event.NoteEvent;
import com.notebookhub.common.event.NoteUpdatedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

@Component
public class NoteEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(NoteEventConsumer.class);

    @KafkaListener(
            topics = "${notebook.kafka.topics.note-events}",
            groupId = "${notebook.kafka.consumer.group-id}"
    )
    public void handle(
            NoteEvent event,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            @Header(KafkaHeaders.OFFSET) long offset
    ) {
        String kind = switch (event) {
            case NoteCreatedEvent c -> "created title=" + c.title();
            case NoteUpdatedEvent u -> "updated title=" + u.title();
            case NoteDeletedEvent d -> "deleted";
        };
        log.info("consumed partition={} offset={} eventId={} noteId={} kind=[{}]",
                partition, offset, event.eventId(), event.noteId(), kind);
    }
}
