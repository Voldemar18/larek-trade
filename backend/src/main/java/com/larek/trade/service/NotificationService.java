package com.larek.trade.service;

import com.larek.trade.domain.Notification;
import com.larek.trade.domain.Player;
import com.larek.trade.domain.Store;
import com.larek.trade.domain.enums.NotificationSeverity;
import com.larek.trade.repository.NotificationRepository;
import com.larek.trade.web.dto.NotificationDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
@Transactional
public class NotificationService {

    private final NotificationRepository repository;

    public NotificationService(NotificationRepository repository) {
        this.repository = repository;
    }

    public void notify(Player player, Store store, NotificationSeverity severity, String type, String message, int gameDay) {
        Notification notification = new Notification();
        notification.setPlayer(player);
        notification.setStore(store);
        notification.setSeverity(severity);
        notification.setType(type);
        notification.setMessage(message.length() > 390 ? message.substring(0, 390) : message);
        notification.setGameDay(gameDay);
        notification.setCreatedAt(Instant.now());
        repository.save(notification);
    }

    @Transactional(readOnly = true)
    public Page<NotificationDto> list(Long playerId, Pageable pageable) {
        return repository.findByPlayerIdOrderByCreatedAtDesc(playerId, pageable).map(this::toDto);
    }

    @Transactional(readOnly = true)
    public long unreadCount(Long playerId) {
        return repository.countByPlayerIdAndReadFalse(playerId);
    }

    public int markAllRead(Long playerId) {
        return repository.markAllRead(playerId);
    }

    public NotificationDto toDto(Notification n) {
        return new NotificationDto(n.getId(), n.getSeverity().name(), n.getType(), n.getMessage(),
                n.getGameDay(), n.getCreatedAt(), n.isRead());
    }
}