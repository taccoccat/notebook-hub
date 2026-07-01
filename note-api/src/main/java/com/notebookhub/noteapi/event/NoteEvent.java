package com.notebookhub.noteapi.event;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

import java.time.Instant;
import java.util.UUID;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = NoteCreatedEvent.class, name = "NoteCreated"),
        @JsonSubTypes.Type(value = NoteUpdatedEvent.class, name = "NoteUpdated"),
        @JsonSubTypes.Type(value = NoteDeletedEvent.class, name = "NoteDeleted")
})
public sealed interface NoteEvent
        permits NoteCreatedEvent, NoteUpdatedEvent, NoteDeletedEvent {

    UUID eventId();

    UUID noteId();

    UUID ownerId();

    Instant occurredAt();
}
