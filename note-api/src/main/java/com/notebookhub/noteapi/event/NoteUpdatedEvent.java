package com.notebookhub.noteapi.event;

import com.notebookhub.noteapi.domain.Note;

import java.time.Instant;
import java.util.UUID;

public record NoteUpdatedEvent(
        UUID eventId,
        UUID noteId,
        UUID ownerId,
        String title,
        Instant occurredAt
) implements NoteEvent {

    public static NoteUpdatedEvent from(Note note) {
        return new NoteUpdatedEvent(
                UUID.randomUUID(),
                note.getId(),
                note.getOwnerId(),
                note.getTitle(),
                Instant.now()
        );
    }
}
