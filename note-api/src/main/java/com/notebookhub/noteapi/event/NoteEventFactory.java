package com.notebookhub.noteapi.event;

import com.notebookhub.common.event.NoteCreatedEvent;
import com.notebookhub.common.event.NoteDeletedEvent;
import com.notebookhub.common.event.NoteUpdatedEvent;
import com.notebookhub.noteapi.domain.Note;

import java.time.Instant;
import java.util.UUID;

public final class NoteEventFactory {

    private NoteEventFactory() {}

    public static NoteCreatedEvent created(Note note) {
        return new NoteCreatedEvent(
                UUID.randomUUID(),
                note.getId(),
                note.getOwnerId(),
                note.getTitle(),
                Instant.now()
        );
    }

    public static NoteUpdatedEvent updated(Note note) {
        return new NoteUpdatedEvent(
                UUID.randomUUID(),
                note.getId(),
                note.getOwnerId(),
                note.getTitle(),
                Instant.now()
        );
    }

    public static NoteDeletedEvent deleted(UUID noteId, UUID ownerId) {
        return new NoteDeletedEvent(
                UUID.randomUUID(),
                noteId,
                ownerId,
                Instant.now()
        );
    }
}
