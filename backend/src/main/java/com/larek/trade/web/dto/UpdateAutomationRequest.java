package com.larek.trade.web.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record UpdateAutomationRequest(
        @NotNull(message = "Флаг включения обязателен") Boolean enabled,
        @NotNull(message = "Лимит бюджета обязателен")
        @DecimalMin(value = "0.00", message = "Лимит не может быть отрицательным") BigDecimal budgetLimit,
        @NotNull(message = "Множитель заказа обязателен")
        @DecimalMin(value = "1.0", message = "Множитель не может быть меньше 1")
        @DecimalMax(value = "5.0", message = "Множитель не может быть больше 5") BigDecimal orderMultiplier,
        Boolean autoTransfer
) {
}