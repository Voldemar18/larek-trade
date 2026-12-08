package com.larek.trade.repository;

import com.larek.trade.domain.SupplierOffer;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SupplierOfferRepository extends JpaRepository<SupplierOffer, Long> {

    @EntityGraph(attributePaths = {"product", "product.category"})
    List<SupplierOffer> findBySupplierIdAndAvailableTrueOrderByProductNameAsc(Long supplierId);

    @EntityGraph(attributePaths = {"product", "supplier"})
    Optional<SupplierOffer> findBySupplierIdAndProductId(Long supplierId, Long productId);

    @Query("""
            select o from SupplierOffer o
            join fetch o.supplier s
            join fetch o.product p
            join fetch p.category
            where o.available = true and p.id in :productIds
            """)
    List<SupplierOffer> findAvailableForProducts(@Param("productIds") List<Long> productIds);
}