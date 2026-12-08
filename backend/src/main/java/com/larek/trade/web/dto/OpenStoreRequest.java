package com.larek.trade.web.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record OpenStoreRequest(
        @NotNull(message = "Место обязательно") Long buildingId,
        @Size(max = 60, message = "Название не длиннее 60 символов") String name
) {
}