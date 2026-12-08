package com.larek.trade.web.dto;

import java.math.BigDecimal;
import java.util.List;

public record SalesSummaryDto(
        BigDecimal revenue,
        BigDecimal cost,
        BigDecimal profit,
        long salesCount,
        List<DailyPointDto> daily,
        List<TopProductDto> topProducts
) {
    public record DailyPointDto(int day, BigDecimal revenue, BigDecimal cost, BigDecimal profit, long customers) {
    }

    public record TopProductDto(String productName, long quantity, BigDecimal revenue) {
    }
}