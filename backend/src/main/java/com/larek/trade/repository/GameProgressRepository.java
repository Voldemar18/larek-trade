package com.larek.trade.repository;

import com.larek.trade.domain.GameProgress;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface GameProgressRepository extends JpaRepository<GameProgress, Long> {
    Optional<GameProgress> findByPlayerId(Long playerId);
}