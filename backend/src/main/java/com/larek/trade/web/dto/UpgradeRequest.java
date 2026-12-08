package com.larek.trade.web.dto;

import jakarta.validation.constraints.NotBlank;

public record UpgradeRequest(
        @NotBlank(message = "Тип улучшения обязателен") String type
) {
}