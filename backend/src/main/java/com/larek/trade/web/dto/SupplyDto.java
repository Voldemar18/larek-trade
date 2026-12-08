package com.larek.trade.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record SupplyDto(
        Long id,
        Long storeId,
        String storeName,
        Long supplierId,
        String supplierName,
        String status,
        int gameDay,
        Instant orderedAt,
        Instant deliveredAt,
        BigDecimal goodsCost,
        BigDecimal deliveryFee,
        BigDecimal totalCost,
        String source,
        List<Item> items
) {
    public record Item(Long productId, String productName, int quantity, BigDecimal unitCost, BigDecimal lineTotal) {
    }
}