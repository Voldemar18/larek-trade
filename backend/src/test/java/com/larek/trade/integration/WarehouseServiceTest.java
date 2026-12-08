package com.larek.trade.integration;

import com.larek.trade.domain.Product;
import com.larek.trade.domain.Store;
import com.larek.trade.exception.InsufficientStockException;
import com.larek.trade.repository.WarehouseItemRepository;
import com.larek.trade.service.WarehouseService;
import com.larek.trade.support.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Складские операции")
class WarehouseServiceTest extends AbstractIntegrationTest {

    @Autowired
    private WarehouseService warehouseService;

    @Autowired
    private WarehouseItemRepository itemRepository;

    @Autowired
    private org.springframework.context.ApplicationContext applicationContext;

    private Store store;
    private Product product;

    @BeforeEach
    void setUp() {
        store = storeRepository.findByPlayerIdOrderByIdAsc(player.getId()).get(0);
        product = productRepository.findByActiveTrueOrderByNameAsc().get(0);
    }

    @Test
    @DisplayName("Приёмка увеличивает остаток и рассчитывает среднюю себестоимость")
    void receiveUpdatesQuantityAndAverageCost() {
        warehouseService.receive(store.getId(), product, 10, new BigDecimal("100.0000"));
        warehouseService.receive(store.getId(), product, 10, new BigDecimal("200.0000"));

        var item = itemRepository.findByWarehouseIdAndProductId(
                warehouseService.requireWarehouse(store.getId()).getId(), product.getId()).orElseThrow();

        assertThat(item.getQuantity()).isEqualTo(20);
        // (10*100 + 10*200) / 20 = 150
        assertThat(item.getAvgCost()).isEqualByComparingTo("150.0000");
    }

    @Test
    @DisplayName("Списание уменьшает остаток и возвращает себестоимость партии")
    void deductReducesQuantityAndReturnsCost() {
        warehouseService.receive(store.getId(), product, 20, new BigDecimal("50.0000"));
        BigDecimal cost = warehouseService.deduct(store.getId(), product.getId(), 5, product.getName());

        assertThat(cost).isEqualByComparingTo("250.0000");
        var item = itemRepository.findByWarehouseIdAndProductId(
                warehouseService.requireWarehouse(store.getId()).getId(), product.getId()).orElseThrow();
        assertThat(item.getQuantity()).isEqualTo(15);
    }

    @Test
    @DisplayName("Списание больше остатка запрещено")
    void cannotDeductMoreThanAvailable() {
        warehouseService.receive(store.getId(), product, 3, new BigDecimal("10.0000"));
        assertThatThrownBy(() -> warehouseService.deduct(store.getId(), product.getId(), 10, product.getName()))
                .isInstanceOf(InsufficientStockException.class);
    }

    @Test
    @DisplayName("Остаток не становится отрицательным после неудачного списания")
    void stockStaysNonNegative() {
        warehouseService.receive(store.getId(), product, 2, new BigDecimal("10.0000"));
        assertThatThrownBy(() -> warehouseService.deduct(store.getId(), product.getId(), 99, product.getName()))
                .isInstanceOf(InsufficientStockException.class);
        var item = itemRepository.findByWarehouseIdAndProductId(
                warehouseService.requireWarehouse(store.getId()).getId(), product.getId()).orElseThrow();
        assertThat(item.getQuantity()).isGreaterThanOrEqualTo(0);
    }

    @Test
    @DisplayName("Переполнение склада отклоняется")
    void cannotExceedCapacity() {
        var warehouse = warehouseService.requireWarehouse(store.getId());
        assertThatThrownBy(() -> warehouseService.receive(store.getId(), product,
                warehouse.getCapacity() + 1, new BigDecimal("1.0000")))
                .hasMessageContaining("Склад переполнен");
    }

    @Test
    @DisplayName("Перемещение товара между магазинами сохраняет суммарное количество")
    void transferKeepsTotalQuantity() {
        Store second = storeRepository.findByPlayerIdOrderByIdAsc(player.getId()).get(0);
        // Второй магазин открываем через сервис, чтобы получить корректную связку склад-магазин
        var slots = buildingRepository.findAllByOrderByIdAsc().stream()
                .filter(b -> b.isBusinessSlot() && !storeRepository.existsByBuildingId(b.getId()))
                .toList();
        var storeService = applicationContext.getBean(com.larek.trade.service.StoreService.class);
        var opened = storeService.openStore(player.getId(),
                new com.larek.trade.web.dto.OpenStoreRequest(slots.get(0).getId(), "Второй тестовый"));
        Store target = storeRepository.findById(opened.id()).orElseThrow();

        warehouseService.receive(second.getId(), product, 30, new BigDecimal("100.0000"));
        long beforeSource = warehouseService.totalUnits(second.getId());
        long beforeTarget = warehouseService.totalUnits(target.getId());

        warehouseService.transfer(player.getId(), second.getId(), target.getId(), product.getId(), 12);

        assertThat(warehouseService.totalUnits(second.getId())).isEqualTo(beforeSource - 12);
        assertThat(warehouseService.totalUnits(target.getId())).isEqualTo(beforeTarget + 12);
    }

    @Test
    @DisplayName("Нельзя переместить больше, чем есть на складе")
    void cannotTransferMoreThanAvailable() {
        var slots = buildingRepository.findAllByOrderByIdAsc().stream()
                .filter(b -> b.isBusinessSlot() && !storeRepository.existsByBuildingId(b.getId()))
                .toList();
        var storeService = applicationContext.getBean(com.larek.trade.service.StoreService.class);
        var opened = storeService.openStore(player.getId(),
                new com.larek.trade.web.dto.OpenStoreRequest(slots.get(0).getId(), "Третий тестовый"));

        assertThatThrownBy(() -> warehouseService.transfer(player.getId(), store.getId(), opened.id(),
                product.getId(), 5000))
                .isInstanceOf(InsufficientStockException.class);
    }

    @Test
    @DisplayName("Нельзя переместить товар в тот же магазин")
    void cannotTransferToSameStore() {
        assertThatThrownBy(() -> warehouseService.transfer(player.getId(), store.getId(), store.getId(),
                product.getId(), 1))
                .hasMessageContaining("тот же магазин");
    }

    @Test
    @DisplayName("Настройки минимального и максимального запаса сохраняются")
    void stockSettingsAreSaved() {
        var dto = warehouseService.updateStockSettings(store.getId(), product.getId(), 7, 70);
        assertThat(dto.minStock()).isEqualTo(7);
        assertThat(dto.maxStock()).isEqualTo(70);
    }

    @Test
    @DisplayName("Максимальный запас должен быть больше минимального")
    void maxStockMustExceedMinStock() {
        assertThatThrownBy(() -> warehouseService.updateStockSettings(store.getId(), product.getId(), 50, 10))
                .hasMessageContaining("больше минимального");
    }

    @Test
    @DisplayName("Позиции ниже минимального остатка попадают в список дефицита")
    void lowStockDetected() {
        warehouseService.updateStockSettings(store.getId(), product.getId(), 20, 60);
        warehouseService.receive(store.getId(), product, 5, new BigDecimal("10.0000"));

        var low = warehouseService.lowStock(store.getId());
        assertThat(low).anyMatch(item -> item.getProduct().getId().equals(product.getId()));
    }
}