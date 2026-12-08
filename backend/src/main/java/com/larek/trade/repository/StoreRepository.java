package com.larek.trade.repository;

import com.larek.trade.domain.Store;
import com.larek.trade.domain.enums.StoreStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface StoreRepository extends JpaRepository<Store, Long> {

    @EntityGraph(attributePaths = {"district", "building"})
    List<Store> findByPlayerIdOrderByIdAsc(Long playerId);

    @EntityGraph(attributePaths = {"district", "building"})
    List<Store> findByPlayerIdAndStatus(Long playerId, StoreStatus status);

    @EntityGraph(attributePaths = {"district", "building", "player"})
    Optional<Store> findWithDistrictById(Long id);

    Optional<Store> findByIdAndPlayerId(Long id, Long playerId);

    @Query("select s from Store s join fetch s.district where s.status = com.larek.trade.domain.enums.StoreStatus.OPEN")
    List<Store> findAllOpenWithDistrict();

    boolean existsByBuildingId(Long buildingId);

    long countByPlayerId(Long playerId);
}