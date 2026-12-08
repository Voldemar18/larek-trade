package com.larek.trade.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreatePlayerRequest(
        @NotBlank(message = "Имя игрока обязательно")
        @Size(min = 2, max = 32, message = "Имя должно содержать от 2 до 32 символов")
        String name
) {
}