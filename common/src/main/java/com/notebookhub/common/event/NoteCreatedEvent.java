package com.notebookhub.common.event;

import java.time.Instant;
import java.util.UUID;

public record NoteCreatedEvent(
        UUID eventId,
        UUID noteId,
        UUID ownerId,
        String title,
        Instant occurredAt
) implements NoteEvent {}
