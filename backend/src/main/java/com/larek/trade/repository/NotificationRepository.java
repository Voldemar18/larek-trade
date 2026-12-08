package com.larek.trade.repository;

import com.larek.trade.domain.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    Page<Notification> findByPlayerIdOrderByCreatedAtDesc(Long playerId, Pageable pageable);

    long countByPlayerIdAndReadFalse(Long playerId);

    @Modifying
    @Query("update Notification n set n.read = true where n.player.id = :playerId and n.read = false")
    int markAllRead(@Param("playerId") Long playerId);
}