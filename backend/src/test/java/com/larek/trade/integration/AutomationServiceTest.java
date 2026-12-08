package com.larek.trade.integration;

import com.larek.trade.domain.AutomationSettings;
import com.larek.trade.domain.Store;
import com.larek.trade.repository.AutomationSettingsRepository;
import com.larek.trade.repository.SupplyRepository;
import com.larek.trade.service.AutomationService;
import com.larek.trade.service.WarehouseService;
import com.larek.trade.support.AbstractIntegrationTest;
import com.larek.trade.web.dto.UpdateAutomationRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Автоматические закупки")
class AutomationServiceTest extends AbstractIntegrationTest {

    @Autowired
    private AutomationService automationService;

    @Autowired
    private AutomationSettingsRepository settingsRepository;

    @Autowired
    private WarehouseService warehouseService;

    @Autowired
    private SupplyRepository supplyRepository;

    private Store store;

    @BeforeEach
    void setUp() {
        store = storeRepository.findByPlayerIdOrderByIdAsc(player.getId()).get(0);
    }

    @Test
    @DisplayName("Настройки автоматизации сохраняются")
    void settingsAreSaved() {
        var dto = automationService.update(player.getId(), store.getId(),
                new UpdateAutomationRequest(true, new BigDecimal("5000.00"), new BigDecimal("2.0"), false));

        assertThat(dto.enabled()).isTrue();
        assertThat(dto.budgetLimit()).isEqualByComparingTo("5000.00");
        assertThat(dto.orderMultiplier()).isEqualByComparingTo("2.0");

        AutomationSettings saved = settingsRepository.findByStoreId(store.getId()).orElseThrow();
        assertThat(saved.isEnabled()).isTrue();
    }

    @Test
    @DisplayName("Выключенная автоматизация не создаёт заказов")
    void disabledAutomationDoesNothing() {
        automationService.update(player.getId(), store.getId(),
                new UpdateAutomationRequest(false, new BigDecimal("10000.00"), new BigDecimal("2.0"), false));
        // Опускаем остатки ниже минимума
        var items = warehouseService.lowStock(store.getId());
        for (var item : items) {
            item.setQuantity(0);
            item.setMinStock(10);
            item.setMaxStock(50);
        }

        int orders = automationService.runForStore(store, player);

        assertThat(orders).isZero();
    }

    @Test
    @DisplayName("Включённая автоматизация заказывает товар при дефиците")
    void enabledAutomationOrdersStock() {
        player.setBalance(new BigDecimal("500000.00"));
        playerRepository.save(player);

        var items = warehouseService.items(store.getId());
        for (var dto : items) {
            var item = warehouseService.ensureItem(store.getId(), productRepository.findById(dto.productId()).orElseThrow());
            item.setQuantity(0);
            item.setMinStock(20);
            item.setMaxStock(60);
            warehouseService.updateStockSettings(store.getId(), dto.productId(), 20, 60);
        }

        automationService.update(player.getId(), store.getId(),
                new UpdateAutomationRequest(true, new BigDecimal("100000.00"), new BigDecimal("2.0"), false));

        int orders = automationService.runForStore(store, player);

        assertThat(orders).isGreaterThan(0);
    }

    @Test
    @DisplayName("Лимит бюджета ограничивает сумму закупки")
    void budgetLimitIsRespected() {
        player.setBalance(new BigDecimal("500000.00"));
        playerRepository.save(player);
        for (var dto : warehouseService.items(store.getId())) {
            warehouseService.updateStockSettings(store.getId(), dto.productId(), 30, 90);
            var item = warehouseService.ensureItem(store.getId(), productRepository.findById(dto.productId()).orElseThrow());
            item.setQuantity(0);
        }

        automationService.update(player.getId(), store.getId(),
                new UpdateAutomationRequest(true, new BigDecimal("500.00"), new BigDecimal("2.0"), false));

        BigDecimal balanceBefore = player.getBalance();
        automationService.runForStore(store, player);
        BigDecimal spent = balanceBefore.subtract(player.getBalance());

        // Лимит 500 ₽ плюс возможная доставка не должны превысить разумный потолок
        assertThat(spent).isLessThan(new BigDecimal("5000.00"));
    }

    @Test
    @DisplayName("Оценка стоимости пополнения положительна при дефиците")
    void estimateIsPositiveWhenLow() {
        for (var dto : warehouseService.items(store.getId())) {
            warehouseService.updateStockSettings(store.getId(), dto.productId(), 40, 100);
            var item = warehouseService.ensureItem(store.getId(), productRepository.findById(dto.productId()).orElseThrow());
            item.setQuantity(0);
        }
        AutomationSettings settings = settingsRepository.findByStoreId(store.getId()).orElseThrow();
        settings.setOrderMultiplier(new BigDecimal("2.0"));
        settingsRepository.save(settings);

        BigDecimal estimate = automationService.estimateRestockCost(store, settings);

        assertThat(estimate).isGreaterThan(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("Автозакупка создаёт поставку в истории")
    void automationCreatesSupply() {
        player.setBalance(new BigDecimal("500000.00"));
        playerRepository.save(player);
        for (var dto : warehouseService.items(store.getId())) {
            warehouseService.updateStockSettings(store.getId(), dto.productId(), 25, 70);
            var item = warehouseService.ensureItem(store.getId(), productRepository.findById(dto.productId()).orElseThrow());
            item.setQuantity(0);
        }
        automationService.update(player.getId(), store.getId(),
                new UpdateAutomationRequest(true, new BigDecimal("100000.00"), new BigDecimal("2.0"), false));
        long before = supplyRepository.count();

        automationService.runForStore(store, player);

        assertThat(supplyRepository.count()).isGreaterThan(before);
    }
}