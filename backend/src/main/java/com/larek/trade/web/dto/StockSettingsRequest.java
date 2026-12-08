package com.larek.trade.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record StockSettingsRequest(
        @NotNull @Min(value = 0, message = "Минимальный остаток не может быть отрицательным")
        Integer minStock,
        @NotNull @Min(value = 1, message = "Максимальный запас должен быть больше нуля")
        @Max(value = 100000, message = "Максимальный запас слишком велик")
        Integer maxStock
) {
}