package com.larek.trade.repository;

import com.larek.trade.domain.FinancialTransaction;
import com.larek.trade.domain.enums.TransactionType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

public interface FinancialTransactionRepository extends JpaRepository<FinancialTransaction, Long> {

    @EntityGraph(attributePaths = "store")
    Page<FinancialTransaction> findByPlayerIdOrderByOccurredAtDesc(Long playerId, Pageable pageable);

    @EntityGraph(attributePaths = "store")
    Page<FinancialTransaction> findByPlayerIdAndTypeOrderByOccurredAtDesc(Long playerId, TransactionType type, Pageable pageable);

    @EntityGraph(attributePaths = "store")
    List<FinancialTransaction> findTop20ByPlayerIdOrderByOccurredAtDesc(Long playerId);

    @Query("select coalesce(sum(t.amount), 0) from FinancialTransaction t where t.player.id = :playerId and t.type = :type")
    BigDecimal sumByType(@Param("playerId") Long playerId, @Param("type") TransactionType type);

    @Query("""
            select t.gameDay as day, coalesce(sum(t.amount), 0) as amount
            from FinancialTransaction t
            where t.player.id = :playerId and t.type = :type and t.gameDay between :fromDay and :toDay
            group by t.gameDay order by t.gameDay
            """)
    List<DailyAmountView> sumByDay(@Param("playerId") Long playerId,
                                   @Param("type") TransactionType type,
                                   @Param("fromDay") int fromDay,
                                   @Param("toDay") int toDay);

    interface DailyAmountView {
        Integer getDay();

        BigDecimal getAmount();
    }
}