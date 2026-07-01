package com.notebookhub.common.event;

import java.time.Instant;
import java.util.UUID;

public record NoteDeletedEvent(
        UUID eventId,
        UUID noteId,
        UUID ownerId,
        Instant occurredAt
) implements NoteEvent {}
