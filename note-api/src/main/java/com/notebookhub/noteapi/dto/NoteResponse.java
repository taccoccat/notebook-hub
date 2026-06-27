package com.notebookhub.noteapi.dto;

import com.notebookhub.noteapi.domain.EnrichmentStatus;
import com.notebookhub.noteapi.domain.Note;
import com.notebookhub.noteapi.domain.NoteType;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record NoteResponse(
        UUID id,
        UUID ownerId,
        String title,
        String content,
        NoteType type,
        String sourceUrl,
        Set<String> tags,
        String summary,
        EnrichmentStatus enrichmentStatus,
        Instant createdAt,
        Instant updatedAt
) {
    public static NoteResponse from(Note note) {
        return new NoteResponse(
                note.getId(),
                note.getOwnerId(),
                note.getTitle(),
                note.getContent(),
                note.getType(),
                note.getSourceUrl(),
                Set.copyOf(note.getTags()),
                note.getSummary(),
                note.getEnrichmentStatus(),
                note.getCreatedAt(),
                note.getUpdatedAt()
        );
    }
}
