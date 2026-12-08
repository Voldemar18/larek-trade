package com.larek.trade.exception;

public class InsufficientStockException extends ApiException {

    public InsufficientStockException(String productName, int requested, int available) {
        super(org.springframework.http.HttpStatus.CONFLICT, "INSUFFICIENT_STOCK",
                "Недостаточно товара «" + productName + "»: запрошено " + requested + ", на складе " + available);
    }
}