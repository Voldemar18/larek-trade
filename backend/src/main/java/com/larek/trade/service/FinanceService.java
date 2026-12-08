package com.larek.trade.service;

import com.larek.trade.common.Money;
import com.larek.trade.domain.FinancialTransaction;
import com.larek.trade.domain.Player;
import com.larek.trade.domain.Store;
import com.larek.trade.domain.enums.TransactionType;
import com.larek.trade.exception.InsufficientFundsException;
import com.larek.trade.repository.FinancialTransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Единственная точка изменения баланса игрока. Любое движение денег
 * фиксируется в журнале финансовых операций с указанием баланса после операции.
 */
@Service
@Transactional
public class FinanceService {

    private static final Logger log = LoggerFactory.getLogger(FinanceService.class);

    private final FinancialTransactionRepository transactionRepository;

    public FinanceService(FinancialTransactionRepository transactionRepository) {
        this.transactionRepository = transactionRepository;
    }

    /**
     * Списание средств. Бросает исключение, если денег не хватает.
     */
    public FinancialTransaction debit(Player player, Store store, TransactionType type, BigDecimal amount,
                                      String referenceType, Long referenceId, String description, int gameDay) {
        BigDecimal normalized = Money.of(amount);
        if (normalized.signum() <= 0) {
            throw new IllegalArgumentException("Сумма списания должна быть положительной");
        }
        if (player.getBalance().compareTo(normalized) < 0) {
            throw new InsufficientFundsException(normalized, player.getBalance());
        }
        return apply(player, store, type, normalized.negate(), referenceType, referenceId, description, gameDay);
    }

    /**
     * Начисление средств.
     */
    public FinancialTransaction credit(Player player, Store store, TransactionType type, BigDecimal amount,
                                       String referenceType, Long referenceId, String description, int gameDay) {
        BigDecimal normalized = Money.of(amount);
        if (normalized.signum() <= 0) {
            throw new IllegalArgumentException("Сумма начисления должна быть положительной");
        }
        return apply(player, store, type, normalized, referenceType, referenceId, description, gameDay);
    }

    /**
     * Проверка возможности списания без изменения баланса.
     */
    public boolean canAfford(Player player, BigDecimal amount) {
        return player.getBalance().compareTo(Money.of(amount)) >= 0;
    }

    private FinancialTransaction apply(Player player, Store store, TransactionType type, BigDecimal signedAmount,
                                       String referenceType, Long referenceId, String description, int gameDay) {
        BigDecimal newBalance = Money.of(player.getBalance().add(signedAmount));
        if (newBalance.signum() < 0) {
            throw new InsufficientFundsException(signedAmount.negate(), player.getBalance());
        }
        player.setBalance(newBalance);
        player.setLastPlayedAt(Instant.now());

        FinancialTransaction tx = new FinancialTransaction();
        tx.setPlayer(player);
        tx.setStore(store);
        tx.setType(type);
        tx.setAmount(Money.of(signedAmount));
        tx.setBalanceAfter(newBalance);
        tx.setReferenceType(referenceType);
        tx.setReferenceId(referenceId);
        tx.setDescription(description);
        tx.setGameDay(gameDay);
        tx.setOccurredAt(Instant.now());

        log.debug("Finance {} {} -> balance {}", type, signedAmount, newBalance);
        return transactionRepository.save(tx);
    }
}