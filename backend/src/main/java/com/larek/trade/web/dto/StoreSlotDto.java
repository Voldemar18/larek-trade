package com.larek.trade.web.dto;

import java.math.BigDecimal;

public record StoreSlotDto(
        Long buildingId,
        String districtCode,
        String districtName,
        String suggestedName,
        BigDecimal price,
        boolean available,
        double x,
        double z,
        BigDecimal expectedTraffic
) {
}