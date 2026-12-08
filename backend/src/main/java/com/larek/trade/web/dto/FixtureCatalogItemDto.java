package com.larek.trade.web.dto;

import java.math.BigDecimal;

public record FixtureCatalogItemDto(
        String type,
        String title,
        String description,
        BigDecimal price,
        int owned,
        int assortmentBonus,
        double attractivenessBonus,
        int capacityBonus,
        String effect,
        String ownedLabel
) {
}