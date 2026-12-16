package com.bertansezgin.puzzle.level;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LevelAttemptRepository extends JpaRepository<LevelAttempt, UUID> {
}
