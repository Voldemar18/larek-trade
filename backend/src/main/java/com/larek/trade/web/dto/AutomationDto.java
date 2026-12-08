package com.larek.trade.web.dto;

import java.math.BigDecimal;
import java.util.List;

public record AutomationDto(
        Long storeId,
        boolean enabled,
        BigDecimal budgetLimit,
        BigDecimal orderMultiplier,
        boolean autoTransfer,
        int lowStockItems,
        BigDecimal estimatedRestockCost,
        List<LowStockDto> alerts
) {
    public record LowStockDto(Long productId, String productName, int quantity, int minStock, int maxStock) {
    }
}