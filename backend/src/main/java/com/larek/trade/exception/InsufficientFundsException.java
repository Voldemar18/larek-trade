package com.larek.trade.exception;

import java.math.BigDecimal;

public class InsufficientFundsException extends ApiException {

    public InsufficientFundsException(BigDecimal required, BigDecimal available) {
        super(org.springframework.http.HttpStatus.CONFLICT, "INSUFFICIENT_FUNDS",
                "Недостаточно средств: требуется " + required + ", доступно " + available);
    }
}