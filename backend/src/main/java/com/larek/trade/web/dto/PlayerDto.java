package com.larek.trade.web.dto;

import java.math.BigDecimal;

public record PlayerDto(
        Long id,
        String name,
        BigDecimal balance,
        int level,
        int experience,
        int gameDay,
        Long currentDistrictId,
        String currentDistrictCode,
        double x,
        double y,
        double z,
        double cameraYaw,
        Long insideStoreId
) {
}