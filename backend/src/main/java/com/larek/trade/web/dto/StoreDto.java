package com.larek.trade.web.dto;

import java.math.BigDecimal;

public record StoreDto(
        Long id,
        String name,
        int level,
        String status,
        Long districtId,
        String districtCode,
        String districtName,
        BigDecimal rent,
        int warehouseCapacity,
        int stockUnits,
        BigDecimal attractiveness,
        BigDecimal openingCost,
        int gameDayOpened,
        Long buildingId,
        double x,
        double z,
        BigDecimal revenueToday,
        BigDecimal revenueTotal,
        int productsCount,
        int lowStockCount,
        boolean automationEnabled,
        int fixturesCount,
        int assortmentLimit,
        String color
) {
}