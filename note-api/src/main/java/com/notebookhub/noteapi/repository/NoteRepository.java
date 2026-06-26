package com.notebookhub.noteapi.repository;

import com.notebookhub.noteapi.domain.Note;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface NoteRepository extends JpaRepository<Note, UUID> {
}
