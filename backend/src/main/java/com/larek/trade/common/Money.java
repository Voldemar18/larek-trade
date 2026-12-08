package com.larek.trade.common;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Единая точка округления денежных значений. Все суммы в системе
 * хранятся с точностью 2 знака, себестоимость единицы - 4 знака.
 */
public final class Money {

    public static final int SCALE = 2;
    public static final int COST_SCALE = 4;
    public static final RoundingMode ROUNDING = RoundingMode.HALF_UP;

    private Money() {
    }

    public static BigDecimal of(BigDecimal value) {
        return value == null ? BigDecimal.ZERO.setScale(SCALE, ROUNDING) : value.setScale(SCALE, ROUNDING);
    }

    public static BigDecimal cost(BigDecimal value) {
        return value == null ? BigDecimal.ZERO.setScale(COST_SCALE, ROUNDING) : value.setScale(COST_SCALE, ROUNDING);
    }

    public static BigDecimal zero() {
        return BigDecimal.ZERO.setScale(SCALE, ROUNDING);
    }

    public static BigDecimal multiply(BigDecimal price, int quantity) {
        return price.multiply(BigDecimal.valueOf(quantity)).setScale(SCALE, ROUNDING);
    }

    public static BigDecimal multiplyCost(BigDecimal price, int quantity) {
        return price.multiply(BigDecimal.valueOf(quantity)).setScale(COST_SCALE, ROUNDING);
    }

    public static boolean isNegative(BigDecimal value) {
        return value != null && value.signum() < 0;
    }

    public static boolean isPositive(BigDecimal value) {
        return value != null && value.signum() > 0;
    }
}