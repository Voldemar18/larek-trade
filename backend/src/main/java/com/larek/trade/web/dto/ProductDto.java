package com.larek.trade.web.dto;

import java.math.BigDecimal;

public record ProductDto(
        Long id,
        String sku,
        String name,
        String categoryCode,
        String categoryName,
        String unit,
        BigDecimal purchasePrice,
        BigDecimal retailPrice,
        BigDecimal baseDemand,
        BigDecimal priceElasticity,
        boolean active
) {
}