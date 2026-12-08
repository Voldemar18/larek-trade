package com.larek.trade.web.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record TransactionDto(
        Long id,
        String type,
        BigDecimal amount,
        BigDecimal balanceAfter,
        String description,
        String storeName,
        int gameDay,
        Instant occurredAt
) {
}