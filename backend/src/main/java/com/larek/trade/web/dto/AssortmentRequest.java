package com.larek.trade.web.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record AssortmentRequest(
        @NotNull(message = "Товар обязателен") Long productId,
        @DecimalMin(value = "0.01", message = "Цена должна быть положительной") BigDecimal sellingPrice,
        Boolean active
) {
}