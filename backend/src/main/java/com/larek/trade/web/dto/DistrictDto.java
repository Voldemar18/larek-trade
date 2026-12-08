package com.larek.trade.web.dto;

import java.math.BigDecimal;
import java.util.List;

public record DistrictDto(
        Long id,
        String code,
        String name,
        String description,
        double minX,
        double maxX,
        double minZ,
        double maxZ,
        BigDecimal wealthIndex,
        BigDecimal footTraffic,
        BigDecimal rentMultiplier,
        BigDecimal openingCostMultiplier,
        BigDecimal priceSensitivity,
        List<String> preferredCategories,
        String colorHex,
        BigDecimal baseOpeningCost,
        BigDecimal baseRent,
        long ownedStores,
        int availableSlots
) {
}