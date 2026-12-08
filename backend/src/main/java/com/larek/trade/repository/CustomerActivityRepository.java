package com.larek.trade.repository;

import com.larek.trade.domain.CustomerActivity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CustomerActivityRepository extends JpaRepository<CustomerActivity, Long> {

    Optional<CustomerActivity> findByStoreIdAndGameDay(Long storeId, int gameDay);

    List<CustomerActivity> findTop30ByStoreIdOrderByGameDayDesc(Long storeId);

    void deleteByGameDayLessThan(int gameDay);
}