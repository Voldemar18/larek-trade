package com.larek.trade.repository;

import com.larek.trade.domain.DemandHistory;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DemandHistoryRepository extends JpaRepository<DemandHistory, Long> {

    @EntityGraph(attributePaths = "product")
    List<DemandHistory> findTop30ByStoreIdAndProductIdOrderByGameDayDesc(Long storeId, Long productId);

    Optional<DemandHistory> findByStoreIdAndProductIdAndGameDay(Long storeId, Long productId, int gameDay);

    @EntityGraph(attributePaths = "product")
    List<DemandHistory> findByStoreIdAndGameDayOrderByUnitsSoldDesc(Long storeId, int gameDay);

    void deleteByGameDayLessThan(int gameDay);
}