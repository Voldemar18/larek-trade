package com.larek.trade.repository;

import com.larek.trade.domain.Supplier;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SupplierRepository extends JpaRepository<Supplier, Long> {

    @EntityGraph(attributePaths = "district")
    List<Supplier> findAllByOrderByIdAsc();

    Optional<Supplier> findByCode(String code);
}