package com.larek.trade.web.dto;

import java.time.Instant;

public record NotificationDto(
        Long id,
        String severity,
        String type,
        String message,
        int gameDay,
        Instant createdAt,
        boolean read
) {
}