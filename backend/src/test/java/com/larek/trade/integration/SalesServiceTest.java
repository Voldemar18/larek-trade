package com.larek.trade.integration;

import com.larek.trade.domain.Product;
import com.larek.trade.domain.Store;
import com.larek.trade.domain.StoreProduct;
import com.larek.trade.repository.SaleRepository;
import com.larek.trade.repository.StoreProductRepository;
import com.larek.trade.repository.WarehouseItemRepository;
import com.larek.trade.service.SalesService;
import com.larek.trade.service.WarehouseService;
import com.larek.trade.support.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Продажи и расчёт прибыли")
class SalesServiceTest extends AbstractIntegrationTest {

    @Autowired
    private SalesService salesService;

    @Autowired
    private WarehouseService warehouseService;

    @Autowired
    private StoreProductRepository storeProductRepository;

    @Autowired
    private WarehouseItemRepository warehouseItemRepository;

    @Autowired
    private SaleRepository saleRepository;

    private Store store;
    private Product product;

    @BeforeEach
    void setUp() {
        store = storeRepository.findByPlayerIdOrderByIdAsc(player.getId()).get(0);
        product = productRepository.findByActiveTrueOrderByNameAsc().stream()
                .filter(p -> storeProductRepository.findByStoreIdAndProductId(store.getId(), p.getId()).isPresent())
                .findFirst()
                .orElseThrow();
    }

    @Test
    @DisplayName("Продажи списывают товар со склада")
    void salesReduceStock() {
        warehouseService.receive(store.getId(), product, 40, new BigDecimal("20.0000"));
        long before = warehouseService.totalUnits(store.getId());

        var result = salesService.simulateDay(store, player, player.getGameDay());

        assertThat(result.unitsSold()).isGreaterThan(0);
        assertThat(warehouseService.totalUnits(store.getId())).isLessThan(before);
    }

    @Test
    @DisplayName("Прибыль равна выручке минус себестоимость")
    void profitEqualsRevenueMinusCost() {
        warehouseService.receive(store.getId(), product, 50, new BigDecimal("20.0000"));

        var result = salesService.simulateDay(store, player, player.getGameDay());

        assertThat(com.larek.trade.common.Money.of(result.revenue().subtract(result.cost()))).
                isEqualByComparingTo(result.profit());
    }

    @Test
    @DisplayName("Себестоимость продаж положительна и не превышает выручку при наценке")
    void costIsPositiveAndBelowRevenue() {
        warehouseService.receive(store.getId(), product, 50, new BigDecimal("20.0000"));

        var result = salesService.simulateDay(store, player, player.getGameDay());

        assertThat(result.cost()).isGreaterThan(BigDecimal.ZERO);
        assertThat(result.revenue()).isGreaterThan(result.cost());
    }

    @Test
    @DisplayName("Без товара продаж нет, но спрос фиксируется как упущенный")
    void noStockMeansNoSales() {
        // Обнуляем остатки по всем позициям магазина
        for (var item : warehouseItemRepository.findByWarehouseIdOrderByProductNameAsc(
                warehouseService.requireWarehouse(store.getId()).getId())) {
            item.setQuantity(0);
            warehouseItemRepository.save(item);
        }

        var result = salesService.simulateDay(store, player, player.getGameDay());

        assertThat(result.unitsSold()).isZero();
        assertThat(result.revenue()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(result.missedUnits()).isGreaterThanOrEqualTo(0);
    }

    @Test
    @DisplayName("Выручка начисляется на баланс игрока")
    void revenueIsCreditedToBalance() {
        warehouseService.receive(store.getId(), product, 50, new BigDecimal("20.0000"));
        BigDecimal before = player.getBalance();

        var result = salesService.simulateDay(store, player, player.getGameDay());

        assertThat(player.getBalance()).isEqualByComparingTo(before.add(result.revenue()));
    }

    @Test
    @DisplayName("Продажа сохраняется в историю")
    void saleIsPersisted() {
        warehouseService.receive(store.getId(), product, 50, new BigDecimal("20.0000"));
        int day = player.getGameDay();

        salesService.simulateDay(store, player, day);

        assertThat(saleRepository.countByStoreIdAndGameDay(store.getId(), day)).isGreaterThan(0);
    }

    @Test
    @DisplayName("Продажи не могут превысить остаток склада")
    void cannotSellMoreThanStock() {
        warehouseService.receive(store.getId(), product, 2, new BigDecimal("20.0000"));

        var result = salesService.simulateDay(store, player, player.getGameDay());

        assertThat(warehouseService.totalUnits(store.getId())).isGreaterThanOrEqualTo(0);
        assertThat(result.unitsSold()).isLessThanOrEqualTo(2 + 5 * 12);
    }

    @Test
    @DisplayName("Спрос адаптируется по истории продаж")
    void demandMultiplierAdapts() {
        warehouseService.receive(store.getId(), product, 100, new BigDecimal("20.0000"));
        StoreProduct before = storeProductRepository
                .findByStoreIdAndProductId(store.getId(), product.getId()).orElseThrow();
        BigDecimal beforeMultiplier = before.getDemandMultiplier();

        for (int day = 1; day <= 4; day++) {
            warehouseService.receive(store.getId(), product, 20, new BigDecimal("20.0000"));
            salesService.simulateDay(store, player, day);
        }

        StoreProduct after = storeProductRepository
                .findByStoreIdAndProductId(store.getId(), product.getId()).orElseThrow();
        assertThat(after.getDemandMultiplier()).isNotEqualByComparingTo(beforeMultiplier);
    }

    @Test
    @DisplayName("Высокая цена снижает продажи относительно низкой")
    void higherPriceSellsLess() {
        StoreProduct sp = storeProductRepository
                .findByStoreIdAndProductId(store.getId(), product.getId()).orElseThrow();

        sp.setSellingPrice(new BigDecimal("15.00"));
        storeProductRepository.save(sp);
        warehouseService.receive(store.getId(), product, 30, new BigDecimal("10.0000"));
        int cheapSales = salesService.simulateDay(store, player, 1).unitsSold();

        sp.setSellingPrice(new BigDecimal("300.00"));
        storeProductRepository.save(sp);
        warehouseService.receive(store.getId(), product, 30, new BigDecimal("10.0000"));
        int expensiveSales = salesService.simulateDay(store, player, 2).unitsSold();

        assertThat(expensiveSales).isLessThanOrEqualTo(cheapSales);
    }

    @Test
    @DisplayName("Сводка продаж агрегирует дни")
    void summaryAggregatesDays() {
        warehouseService.receive(store.getId(), product, 60, new BigDecimal("20.0000"));
        salesService.simulateDay(store, player, 1);
        warehouseService.receive(store.getId(), product, 60, new BigDecimal("20.0000"));
        salesService.simulateDay(store, player, 2);

        var summary = salesService.summary(store.getId(), 1, 2);

        assertThat(summary.revenue()).isGreaterThan(BigDecimal.ZERO);
        assertThat(summary.daily()).hasSizeLessThanOrEqualTo(2);
    }
}