package com.larek.trade.repository;

import com.larek.trade.domain.StoreFixture;
import com.larek.trade.domain.enums.FixtureType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StoreFixtureRepository extends JpaRepository<StoreFixture, Long> {

    List<StoreFixture> findByStoreIdOrderBySlotIndexAsc(Long storeId);

    int countByStoreIdAndType(Long storeId, FixtureType type);

    int countByStoreId(Long storeId);
}