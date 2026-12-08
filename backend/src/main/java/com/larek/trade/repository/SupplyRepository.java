package com.larek.trade.repository;

import com.larek.trade.domain.Supply;
import com.larek.trade.domain.enums.SupplyStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SupplyRepository extends JpaRepository<Supply, Long> {

    @EntityGraph(attributePaths = {"supplier", "store"})
    Page<Supply> findByStoreIdOrderByOrderedAtDesc(Long storeId, Pageable pageable);

    @EntityGraph(attributePaths = {"supplier", "store"})
    Page<Supply> findByPlayerIdOrderByOrderedAtDesc(Long playerId, Pageable pageable);

    List<Supply> findByStoreIdAndStatus(Long storeId, SupplyStatus status);
}