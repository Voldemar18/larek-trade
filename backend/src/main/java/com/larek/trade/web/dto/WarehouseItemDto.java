package com.larek.trade.web.dto;

import java.math.BigDecimal;

public record WarehouseItemDto(
        Long id,
        Long productId,
        String sku,
        String productName,
        String categoryCode,
        String unit,
        int quantity,
        int minStock,
        int maxStock,
        BigDecimal avgCost,
        BigDecimal sellingPrice,
        boolean active,
        BigDecimal demandMultiplier,
        BigDecimal stockValue,
        boolean lowStock
) {
}