package com.larek.trade.web.dto;

import java.math.BigDecimal;
import java.util.List;

public record ProgressDto(
        int level,
        int experience,
        int experienceToNext,
        String levelTitle,
        BigDecimal totalRevenue,
        BigDecimal totalProfit,
        int storesOpened,
        int upgradesBought,
        int totalSalesCount,
        List<String> unlockedFeatures,
        List<MilestoneDto> milestones
) {
    public record MilestoneDto(String code, String title, String description, boolean achieved, boolean unlocked) {
    }
}