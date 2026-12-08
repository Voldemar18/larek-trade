package com.larek.trade.web.dto;

import java.math.BigDecimal;

public record CategoryDto(Long id, String code, String name, BigDecimal baseDemand, String icon) {
}