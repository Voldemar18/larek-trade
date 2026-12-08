package com.larek.trade.web.dto;

import java.math.BigDecimal;

public record FixtureDto(
        Long id,
        String type,
        String title,
        int slotIndex,
        BigDecimal cost,
        BigDecimal resaleValue,
        int gameDay
) {
}