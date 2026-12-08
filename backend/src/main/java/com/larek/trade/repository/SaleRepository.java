package com.larek.trade.repository;

import com.larek.trade.domain.Sale;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface SaleRepository extends JpaRepository<Sale, Long> {

    @EntityGraph(attributePaths = "store")
    Page<Sale> findByPlayerIdOrderByOccurredAtDesc(Long playerId, Pageable pageable);

    @EntityGraph(attributePaths = "store")
    Page<Sale> findByStoreIdOrderByOccurredAtDesc(Long storeId, Pageable pageable);

    Optional<Sale> findFirstByPlayerIdOrderByOccurredAtDesc(Long playerId);

    @Query("""
            select s.gameDay as day,
                   coalesce(sum(s.grossAmount), 0) as revenue,
                   coalesce(sum(s.costAmount), 0) as cost,
                   coalesce(sum(s.profit), 0) as profit,
                   coalesce(sum(s.customers), 0) as customers
            from Sale s
            where s.store.id = :storeId and s.gameDay between :fromDay and :toDay
            group by s.gameDay
            order by s.gameDay
            """)
    List<DailySalesView> aggregateByDay(@Param("storeId") Long storeId,
                                        @Param("fromDay") int fromDay,
                                        @Param("toDay") int toDay);

    @Query("""
            select coalesce(sum(s.grossAmount), 0), coalesce(sum(s.costAmount), 0), coalesce(sum(s.profit), 0), count(s)
            from Sale s
            where s.player.id = :playerId
            """)
    Object[] totalsForPlayer(@Param("playerId") Long playerId);

    @Query("select coalesce(sum(s.grossAmount), 0) from Sale s where s.store.id = :storeId")
    BigDecimal totalRevenueForStore(@Param("storeId") Long storeId);

    @Query("select coalesce(sum(s.grossAmount), 0) from Sale s where s.store.id = :storeId and s.gameDay = :day")
    BigDecimal revenueForStoreOnDay(@Param("storeId") Long storeId, @Param("day") int day);

    @Query("select coalesce(sum(s.grossAmount), 0) from Sale s where s.store.id = :storeId and s.occurredAt >= :since")
    BigDecimal revenueSince(@Param("storeId") Long storeId, @Param("since") Instant since);

    long countByStoreIdAndGameDay(Long storeId, int gameDay);

    interface DailySalesView {
        Integer getDay();

        BigDecimal getRevenue();

        BigDecimal getCost();

        BigDecimal getProfit();

        Long getCustomers();
    }
}