package com.larek.trade.repository;

import com.larek.trade.domain.SaleItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface SaleItemRepository extends JpaRepository<SaleItem, Long> {

    @Query("""
            select si.product.name as productName, sum(si.quantity) as quantity, sum(si.lineTotal) as revenue
            from SaleItem si
            where si.sale.store.id = :storeId and si.sale.gameDay >= :fromDay
            group by si.product.name
            order by sum(si.quantity) desc
            """)
    List<TopProductView> topProducts(@Param("storeId") Long storeId, @Param("fromDay") int fromDay);

    @Query("select si from SaleItem si join fetch si.product where si.sale.id = :saleId")
    List<SaleItem> findBySaleIdWithProduct(@Param("saleId") Long saleId);

    interface TopProductView {
        String getProductName();

        Long getQuantity();

        java.math.BigDecimal getRevenue();
    }
}