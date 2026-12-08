package com.larek.trade.web.dto;

import java.math.BigDecimal;

public record SupplierDto(
        Long id,
        String code,
        String name,
        String description,
        String districtCode,
        BigDecimal deliveryFee,
        BigDecimal minOrderValue,
        int leadTimeHours,
        BigDecimal reliability,
        int offersCount
) {
}