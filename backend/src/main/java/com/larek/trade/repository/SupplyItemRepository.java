package com.larek.trade.repository;

import com.larek.trade.domain.SupplyItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface SupplyItemRepository extends JpaRepository<SupplyItem, Long> {

    @Query("select si from SupplyItem si join fetch si.product where si.supply.id = :supplyId")
    List<SupplyItem> findBySupplyIdWithProduct(@Param("supplyId") Long supplyId);
}