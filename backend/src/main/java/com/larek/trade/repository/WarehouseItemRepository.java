package com.larek.trade.repository;

import com.larek.trade.domain.WarehouseItem;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface WarehouseItemRepository extends JpaRepository<WarehouseItem, Long> {

    @EntityGraph(attributePaths = {"product", "product.category"})
    List<WarehouseItem> findByWarehouseIdOrderByProductNameAsc(Long warehouseId);

    @EntityGraph(attributePaths = {"product", "product.category"})
    Optional<WarehouseItem> findByWarehouseIdAndProductId(Long warehouseId, Long productId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from WarehouseItem i where i.warehouse.id = :warehouseId and i.product.id = :productId")
    Optional<WarehouseItem> findForUpdate(@Param("warehouseId") Long warehouseId, @Param("productId") Long productId);

    @Query("select coalesce(sum(i.quantity), 0) from WarehouseItem i where i.warehouse.id = :warehouseId")
    long sumQuantity(@Param("warehouseId") Long warehouseId);

    @Query("""
            select i from WarehouseItem i
            join fetch i.product p
            join fetch p.category
            where i.warehouse.id = :warehouseId and i.quantity <= i.minStock
            """)
    List<WarehouseItem> findLowStock(@Param("warehouseId") Long warehouseId);

    @Query("select i from WarehouseItem i where i.warehouse.id in :warehouseIds and i.quantity <= i.minStock")
    List<WarehouseItem> findLowStockForWarehouses(@Param("warehouseIds") List<Long> warehouseIds);
}