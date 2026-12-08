package com.larek.trade.web.dto;

import java.math.BigDecimal;
import java.util.List;

public record FinanceSummaryDto(
        BigDecimal balance,
        BigDecimal revenue,
        BigDecimal purchases,
        BigDecimal rent,
        BigDecimal salaries,
        BigDecimal openingCosts,
        BigDecimal upgradeCosts,
        BigDecimal withdrawals,
        BigDecimal totalExpenses,
        BigDecimal netProfit,
        BigDecimal inventoryValue,
        int gameDay,
        List<SalesSummaryDto.DailyPointDto> daily
) {
}