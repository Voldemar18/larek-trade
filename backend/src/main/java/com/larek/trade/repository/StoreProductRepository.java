package com.larek.trade.repository;

import com.larek.trade.domain.StoreProduct;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface StoreProductRepository extends JpaRepository<StoreProduct, Long> {

    @EntityGraph(attributePaths = {"product", "product.category"})
    List<StoreProduct> findByStoreIdOrderByProductNameAsc(Long storeId);

    @EntityGraph(attributePaths = {"product", "product.category"})
    List<StoreProduct> findByStoreIdAndActiveTrue(Long storeId);

    Optional<StoreProduct> findByStoreIdAndProductId(Long storeId, Long productId);

    @Query("select count(sp) from StoreProduct sp where sp.store.id = :storeId and sp.active = true")
    long countActive(@Param("storeId") Long storeId);

    @Query("select sp from StoreProduct sp join fetch sp.product p join fetch p.category where sp.store.id = :storeId and sp.active = true")
    List<StoreProduct> findActiveWithProduct(@Param("storeId") Long storeId);
}