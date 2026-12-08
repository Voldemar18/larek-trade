package com.larek.trade.unit;

import com.larek.trade.common.Money;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Денежные расчёты и округление")
class MoneyTest {

    @Test
    @DisplayName("Округление денег использует HALF_UP до двух знаков")
    void roundsToTwoDecimals() {
        assertThat(Money.of(new BigDecimal("10.005"))).isEqualByComparingTo("10.01");
        assertThat(Money.of(new BigDecimal("10.004"))).isEqualByComparingTo("10.00");
        assertThat(Money.of(new BigDecimal("-10.005"))).isEqualByComparingTo("-10.01");
    }

    @Test
    @DisplayName("Себестоимость хранится с точностью четыре знака")
    void costScaleIsFour() {
        BigDecimal cost = Money.cost(new BigDecimal("12.34567"));
        assertThat(cost.scale()).isEqualTo(4);
        assertThat(cost).isEqualByComparingTo("12.3457");
    }

    @Test
    @DisplayName("Умножение цены на количество округляется корректно")
    void multipliesPriceByQuantity() {
        assertThat(Money.multiply(new BigDecimal("19.99"), 3)).isEqualByComparingTo("59.97");
        assertThat(Money.multiply(new BigDecimal("0.005"), 1)).isEqualByComparingTo("0.01");
        assertThat(Money.multiplyCost(new BigDecimal("1.23456"), 3)).isEqualByComparingTo("3.7037");
    }

    @Test
    @DisplayName("Нулевые и null-значения приводятся к нулю без ошибок")
    void handlesNullAndZero() {
        assertThat(Money.of(null)).isEqualByComparingTo("0.00");
        assertThat(Money.cost(null)).isEqualByComparingTo("0.0000");
        assertThat(Money.zero()).isEqualByComparingTo("0.00");
    }
}