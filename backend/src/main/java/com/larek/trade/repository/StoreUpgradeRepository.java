package com.larek.trade.repository;

import com.larek.trade.domain.StoreUpgrade;
import com.larek.trade.domain.enums.UpgradeType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface StoreUpgradeRepository extends JpaRepository<StoreUpgrade, Long> {

    List<StoreUpgrade> findByStoreIdOrderByAppliedAtAsc(Long storeId);

    Optional<StoreUpgrade> findFirstByStoreIdAndTypeOrderByLevelToDesc(Long storeId, UpgradeType type);

    int countByStoreIdAndType(Long storeId, UpgradeType type);
}