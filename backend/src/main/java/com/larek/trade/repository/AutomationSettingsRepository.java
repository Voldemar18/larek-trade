package com.larek.trade.repository;

import com.larek.trade.domain.AutomationSettings;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AutomationSettingsRepository extends JpaRepository<AutomationSettings, Long> {
    Optional<AutomationSettings> findByStoreId(Long storeId);

    List<AutomationSettings> findByStoreIdIn(List<Long> storeIds);

    List<AutomationSettings> findByEnabledTrue();
}