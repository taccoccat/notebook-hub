package com.notebookhub.noteapi.event;

import com.notebookhub.noteapi.domain.Note;

import java.time.Instant;
import java.util.UUID;

public record NoteCreatedEvent(
        UUID eventId,
        UUID noteId,
        UUID ownerId,
        String title,
        Instant occurredAt
) implements NoteEvent {

    public static NoteCreatedEvent from(Note note) {
        return new NoteCreatedEvent(
                UUID.randomUUID(),
                note.getId(),
                note.getOwnerId(),
                note.getTitle(),
                Instant.now()
        );
    }
}
