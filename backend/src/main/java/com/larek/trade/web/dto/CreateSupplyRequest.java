package com.larek.trade.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record CreateSupplyRequest(
        @NotNull(message = "Поставщик обязателен") Long supplierId,
        @NotEmpty(message = "Нужно выбрать хотя бы один товар") @Valid List<Line> items,
        Boolean deliverImmediately
) {
    public record Line(
            @NotNull(message = "Товар обязателен") Long productId,
            @NotNull @Min(value = 1, message = "Количество должно быть положительным") Integer quantity
    ) {
    }
}