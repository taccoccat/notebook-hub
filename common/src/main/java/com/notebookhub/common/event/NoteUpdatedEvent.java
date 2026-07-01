package com.notebookhub.common.event;

import java.time.Instant;
import java.util.UUID;

public record NoteUpdatedEvent(
        UUID eventId,
        UUID noteId,
        UUID ownerId,
        String title,
        Instant occurredAt
) implements NoteEvent {}
