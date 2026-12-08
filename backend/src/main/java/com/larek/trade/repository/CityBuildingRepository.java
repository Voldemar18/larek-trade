package com.larek.trade.repository;

import com.larek.trade.domain.CityBuilding;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CityBuildingRepository extends JpaRepository<CityBuilding, Long> {

    @EntityGraph(attributePaths = "district")
    List<CityBuilding> findAllByOrderByIdAsc();

    @EntityGraph(attributePaths = "district")
    List<CityBuilding> findByBusinessSlotTrueAndDistrictId(Long districtId);

    long countByBusinessSlotTrue();
}