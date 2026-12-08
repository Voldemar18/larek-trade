package com.larek.trade.web.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record TransferRequest(
        @NotNull(message = "Товар обязателен") Long productId,
        @NotNull(message = "Магазин назначения обязателен") Long toStoreId,
        @NotNull @Min(value = 1, message = "Количество должно быть положительным") Integer quantity
) {
}