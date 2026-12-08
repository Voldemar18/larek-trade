package com.larek.trade.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record SaleDto(
        Long id,
        int gameDay,
        Instant occurredAt,
        BigDecimal grossAmount,
        BigDecimal costAmount,
        BigDecimal profit,
        int itemsCount,
        int customers,
        String storeName,
        Long storeId,
        String source,
        List<SaleItemDto> items
) {
    public record SaleItemDto(Long productId, String productName, int quantity, BigDecimal unitPrice,
                              BigDecimal lineTotal) {
    }
}