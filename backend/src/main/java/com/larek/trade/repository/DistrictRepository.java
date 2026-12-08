package com.larek.trade.repository;

import com.larek.trade.domain.District;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DistrictRepository extends JpaRepository<District, Long> {
    Optional<District> findByCode(String code);

    List<District> findAllByOrderByIdAsc();
}