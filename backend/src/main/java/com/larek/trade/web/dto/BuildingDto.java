package com.larek.trade.web.dto;

import java.math.BigDecimal;

public record BuildingDto(
        Long id,
        String type,
        String name,
        double x,
        double z,
        double width,
        double depth,
        double height,
        double rotation,
        String color,
        boolean interactive,
        Long districtId,
        String districtCode,
        Long supplierId,
        String supplierName,
        boolean businessSlot,
        BigDecimal slotPrice,
        Long storeId,
        String storeName
) {
}