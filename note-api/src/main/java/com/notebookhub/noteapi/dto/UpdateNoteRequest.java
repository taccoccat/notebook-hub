package com.notebookhub.noteapi.dto;

import com.notebookhub.noteapi.domain.NoteType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.URL;

import java.util.Set;

public record UpdateNoteRequest(
        @NotBlank @Size(max = 500) String title,
        String content,
        @NotNull NoteType type,
        @URL @Size(max = 2048) String sourceUrl,
        Set<@NotBlank @Size(max = 100) String> tags
) {}
