package com.larek.trade.web.dto;

import jakarta.validation.constraints.NotBlank;

public record BuyFixtureRequest(
        @NotBlank(message = "Тип обстановки обязателен") String type
) {
}