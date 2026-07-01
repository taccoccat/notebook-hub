package com.notebookhub.noteapi.event;

import java.time.Instant;
import java.util.UUID;

public record NoteDeletedEvent(
        UUID eventId,
        UUID noteId,
        UUID ownerId,
        Instant occurredAt
) implements NoteEvent {

    public static NoteDeletedEvent of(UUID noteId, UUID ownerId) {
        return new NoteDeletedEvent(
                UUID.randomUUID(),
                noteId,
                ownerId,
                Instant.now()
        );
    }
}
