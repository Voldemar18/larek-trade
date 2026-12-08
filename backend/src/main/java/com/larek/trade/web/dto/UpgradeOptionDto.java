package com.larek.trade.web.dto;

import java.math.BigDecimal;

public record UpgradeOptionDto(
        String type,
        String title,
        String description,
        int currentLevel,
        int nextLevel,
        BigDecimal cost,
        boolean affordable,
        boolean maxed,
        String effect
) {
}