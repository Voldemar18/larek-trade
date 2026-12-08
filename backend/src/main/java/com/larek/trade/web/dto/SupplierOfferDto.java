package com.larek.trade.web.dto;

import java.math.BigDecimal;

public record SupplierOfferDto(
        Long productId,
        String sku,
        String productName,
        String categoryCode,
        String unit,
        BigDecimal unitPrice,
        int minQuantity,
        BigDecimal suggestedRetailPrice,
        BigDecimal marginPercent
) {
}