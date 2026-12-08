package com.larek.trade.integration;

import com.larek.trade.domain.Store;
import com.larek.trade.domain.enums.TransactionType;
import com.larek.trade.exception.InsufficientFundsException;
import com.larek.trade.repository.FinancialTransactionRepository;
import com.larek.trade.service.FinanceService;
import com.larek.trade.support.AbstractIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Финансовые операции")
class FinanceServiceTest extends AbstractIntegrationTest {

    @Autowired
    private FinanceService financeService;

    @Autowired
    private FinancialTransactionRepository transactionRepository;

    @Test
    @DisplayName("Начисление увеличивает баланс и пишет журнал")
    void creditIncreasesBalanceAndWritesJournal() {
        BigDecimal before = player.getBalance();
        financeService.credit(player, null, TransactionType.SALE_REVENUE, new BigDecimal("1000.00"),
                "TEST", 1L, "Тестовое начисление", 1);

        assertThat(player.getBalance()).isEqualByComparingTo(before.add(new BigDecimal("1000.00")));
        var last = transactionRepository.findTop20ByPlayerIdOrderByOccurredAtDesc(player.getId()).get(0);
        assertThat(last.getType()).isEqualTo(TransactionType.SALE_REVENUE);
        assertThat(last.getAmount()).isEqualByComparingTo("1000.00");
        assertThat(last.getBalanceAfter()).isEqualByComparingTo(player.getBalance());
    }

    @Test
    @DisplayName("Списание уменьшает баланс")
    void debitDecreasesBalance() {
        BigDecimal before = player.getBalance();
        financeService.debit(player, null, TransactionType.PURCHASE_EXPENSE, new BigDecimal("500.00"),
                "TEST", 1L, "Тестовая закупка", 1);

        assertThat(player.getBalance()).isEqualByComparingTo(before.subtract(new BigDecimal("500.00")));
    }

    @Test
    @DisplayName("Списание больше баланса запрещено")
    void cannotDebitMoreThanBalance() {
        BigDecimal tooMuch = player.getBalance().add(new BigDecimal("1.00"));
        assertThatThrownBy(() -> financeService.debit(player, null, TransactionType.PURCHASE_EXPENSE, tooMuch,
                "TEST", 1L, "Слишком много", 1))
                .isInstanceOf(InsufficientFundsException.class);
        assertThat(player.getBalance()).isGreaterThanOrEqualTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("Баланс не может стать отрицательным")
    void balanceNeverGoesNegative() {
        assertThatThrownBy(() -> financeService.debit(player, null, TransactionType.ADJUSTMENT,
                new BigDecimal("999999999.00"), "TEST", 1L, "Огромная сумма", 1))
                .isInstanceOf(InsufficientFundsException.class);
        assertThat(player.getBalance().signum()).isGreaterThanOrEqualTo(0);
    }

    @Test
    @DisplayName("Нулевые и отрицательные суммы отклоняются")
    void rejectsNonPositiveAmounts() {
        assertThatThrownBy(() -> financeService.credit(player, null, TransactionType.ADJUSTMENT,
                BigDecimal.ZERO, "TEST", 1L, "Ноль", 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> financeService.debit(player, null, TransactionType.ADJUSTMENT,
                new BigDecimal("-100.00"), "TEST", 1L, "Минус", 1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Баланс после операции всегда равен сумме всех операций")
    void balanceEqualsSumOfTransactions() {
        financeService.credit(player, null, TransactionType.SALE_REVENUE, new BigDecimal("250.50"),
                "TEST", 1L, "Доход", 1);
        financeService.debit(player, null, TransactionType.RENT_EXPENSE, new BigDecimal("100.25"),
                "TEST", 1L, "Аренда", 1);

        var all = transactionRepository.findByPlayerIdOrderByOccurredAtDesc(player.getId(),
                org.springframework.data.domain.PageRequest.of(0, 100)).getContent();
        BigDecimal sum = all.stream()
                .map(t -> t.getAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        assertThat(player.getBalance()).isEqualByComparingTo(sum);
    }

    @Test
    @DisplayName("Проверка достаточности средств не меняет баланс")
    void canAffordDoesNotMutate() {
        BigDecimal before = player.getBalance();
        assertThat(financeService.canAfford(player, new BigDecimal("10.00"))).isTrue();
        assertThat(financeService.canAfford(player, before.add(new BigDecimal("1.00")))).isFalse();
        assertThat(player.getBalance()).isEqualByComparingTo(before);
    }
}