package com.notebookhub.noteapi.repository;

import com.notebookhub.noteapi.domain.Note;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface NoteRepository extends JpaRepository<Note, UUID> {

    @Query("""
            SELECT DISTINCT n FROM Note n
            LEFT JOIN n.tags t
            WHERE n.ownerId = :ownerId
              AND (:tag = '' OR t = :tag)
              AND (:q = '' OR LOWER(n.title) LIKE LOWER(CONCAT('%', :q, '%'))
                           OR LOWER(n.content) LIKE LOWER(CONCAT('%', :q, '%')))
            """)
    Page<Note> search(
            @Param("ownerId") UUID ownerId,
            @Param("tag") String tag,
            @Param("q") String q,
            Pageable pageable
    );
}
