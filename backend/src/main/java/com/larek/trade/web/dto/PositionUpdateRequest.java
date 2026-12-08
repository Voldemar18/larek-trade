package com.larek.trade.web.dto;

import jakarta.validation.constraints.NotNull;

public record PositionUpdateRequest(
        @NotNull(message = "x обязателен") Double x,
        @NotNull(message = "y обязателен") Double y,
        @NotNull(message = "z обязателен") Double z,
        Double cameraYaw,
        Long districtId
) {
}