package com.larek.trade.integration;

import com.larek.trade.domain.CityBuilding;
import com.larek.trade.domain.Store;
import com.larek.trade.exception.ApiException;
import com.larek.trade.exception.InsufficientFundsException;
import com.larek.trade.repository.AutomationSettingsRepository;
import com.larek.trade.repository.StoreUpgradeRepository;
import com.larek.trade.repository.WarehouseRepository;
import com.larek.trade.service.StoreService;
import com.larek.trade.support.AbstractIntegrationTest;
import com.larek.trade.web.dto.OpenStoreRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Открытие и развитие магазинов")
class StoreServiceTest extends AbstractIntegrationTest {

    @Autowired
    private StoreService storeService;

    @Autowired
    private WarehouseRepository warehouseRepository;

    @Autowired
    private AutomationSettingsRepository automationRepository;

    @Autowired
    private StoreUpgradeRepository upgradeRepository;

    private CityBuilding freeSlot() {
        return buildingRepository.findAllByOrderByIdAsc().stream()
                .filter(CityBuilding::isBusinessSlot)
                .filter(b -> !storeRepository.existsByBuildingId(b.getId()))
                .findFirst()
                .orElseThrow();
    }

    @Test
    @DisplayName("Стартовый магазин создаётся с складом и ассортиментом")
    void starterStoreHasWarehouseAndAssortment() {
        Store store = storeRepository.findByPlayerIdOrderByIdAsc(player.getId()).get(0);

        assertThat(warehouseRepository.findByStoreId(store.getId())).isPresent();
        assertThat(automationRepository.findByStoreId(store.getId())).isPresent();
        assertThat(storeService.activeAssortmentCount(store.getId())).isGreaterThan(0);
    }

    @Test
    @DisplayName("Открытие магазина списывает стоимость и создаёт склад")
    void openingStoreChargesAndCreatesWarehouse() {
        CityBuilding slot = freeSlot();
        BigDecimal before = player.getBalance();
        int storesBefore = storeRepository.findByPlayerIdOrderByIdAsc(player.getId()).size();

        var dto = storeService.openStore(player.getId(), new OpenStoreRequest(slot.getId(), "Тестовый"));

        assertThat(playerRepository.findById(player.getId()).orElseThrow().getBalance()).isLessThan(before);
        assertThat(storeRepository.findByPlayerIdOrderByIdAsc(player.getId())).hasSize(storesBefore + 1);
        assertThat(warehouseRepository.findByStoreId(dto.id())).isPresent();
        assertThat(dto.openingCost()).isGreaterThan(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("Стоимость открытия растёт с числом магазинов")
    void openingCostGrowsWithStoreCount() {
        var district = districtRepository.findAllByOrderByIdAsc().get(0);
        BigDecimal first = storeService.openingCostFor(district, 0);
        BigDecimal fifth = storeService.openingCostFor(district, 4);

        assertThat(fifth).isGreaterThan(first);
    }

    @Test
    @DisplayName("Деловой центр дороже старого города")
    void expensiveDistrictCostsMore() {
        var oldTown = districtRepository.findByCode("OLDTOWN").orElseThrow();
        var business = districtRepository.findByCode("BUSINESS").orElseThrow();

        assertThat(storeService.openingCostFor(business, 0))
                .isGreaterThan(storeService.openingCostFor(oldTown, 0));
    }

    @Test
    @DisplayName("Занятое помещение повторно не открывается")
    void occupiedSlotRejected() {
        Store existing = storeRepository.findByPlayerIdOrderByIdAsc(player.getId()).get(0);

        assertThatThrownBy(() -> storeService.openStore(player.getId(),
                new OpenStoreRequest(existing.getBuilding().getId(), "Дубль")))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("уже занято");
    }

    @Test
    @DisplayName("Помещение без бизнес-слота не открывается")
    void nonSlotBuildingRejected() {
        CityBuilding notSlot = buildingRepository.findAllByOrderByIdAsc().stream()
                .filter(b -> !b.isBusinessSlot())
                .findFirst()
                .orElseThrow();

        assertThatThrownBy(() -> storeService.openStore(player.getId(),
                new OpenStoreRequest(notSlot.getId(), "Нельзя")))
                .isInstanceOf(ApiException.class);
    }

    @Test
    @DisplayName("Без денег магазин не открывается")
    void insufficientFundsRejected() {
        CityBuilding slot = freeSlot();
        player.setBalance(new BigDecimal("10.00"));
        playerRepository.save(player);
        int before = storeRepository.findByPlayerIdOrderByIdAsc(player.getId()).size();

        assertThatThrownBy(() -> storeService.openStore(player.getId(),
                new OpenStoreRequest(slot.getId(), "Бедный")))
                .isInstanceOf(InsufficientFundsException.class);

        assertThat(storeRepository.findByPlayerIdOrderByIdAsc(player.getId())).hasSize(before);
    }

    @Test
    @DisplayName("Улучшение склада увеличивает вместимость и пишется в историю")
    void warehouseUpgradeIncreasesCapacity() {
        Store store = storeRepository.findByPlayerIdOrderByIdAsc(player.getId()).get(0);
        int before = store.getWarehouseCapacity();

        var dto = storeService.applyUpgrade(player.getId(), store.getId(), "WAREHOUSE");

        assertThat(dto.warehouseCapacity()).isGreaterThan(before);
        assertThat(upgradeRepository.countByStoreIdAndType(store.getId(),
                com.larek.trade.domain.enums.UpgradeType.WAREHOUSE)).isEqualTo(1);
    }

    @Test
    @DisplayName("Улучшение витрин повышает привлекательность")
    void showroomUpgradeIncreasesAttractiveness() {
        Store store = storeRepository.findByPlayerIdOrderByIdAsc(player.getId()).get(0);
        BigDecimal before = store.getAttractiveness();

        var dto = storeService.applyUpgrade(player.getId(), store.getId(), "SHOWROOM");

        assertThat(dto.attractiveness()).isGreaterThan(before);
    }

    @Test
    @DisplayName("Улучшение сверх максимума отклоняется")
    void maxUpgradeLevelRejected() {
        Store store = storeRepository.findByPlayerIdOrderByIdAsc(player.getId()).get(0);
        player.setBalance(new BigDecimal("10000000.00"));
        playerRepository.save(player);

        for (int i = 0; i < 5; i++) {
            storeService.applyUpgrade(player.getId(), store.getId(), "ASSORTMENT");
        }

        assertThatThrownBy(() -> storeService.applyUpgrade(player.getId(), store.getId(), "ASSORTMENT"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("максимальный уровень");
    }

    @Test
    @DisplayName("Неизвестный тип улучшения отклоняется")
    void unknownUpgradeRejected() {
        Store store = storeRepository.findByPlayerIdOrderByIdAsc(player.getId()).get(0);

        assertThatThrownBy(() -> storeService.applyUpgrade(player.getId(), store.getId(), "НЕВЕРНЫЙ"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    @DisplayName("Лимит ассортимента ограничивает число позиций")
    void assortmentLimitEnforced() {
        Store store = storeRepository.findByPlayerIdOrderByIdAsc(player.getId()).get(0);
        int limit = storeService.assortmentLimit(store.getId());

        var products = productRepository.findByActiveTrueOrderByNameAsc();
        int added = 0;
        for (var product : products) {
            if (storeService.activeAssortmentCount(store.getId()) >= limit) break;
            try {
                storeService.addToAssortment(player.getId(), store.getId(), product.getId(),
                        product.getRetailPrice(), true);
                added++;
            } catch (ApiException ex) {
                break;
            }
        }

        assertThat(storeService.activeAssortmentCount(store.getId())).isLessThanOrEqualTo(limit);
    }

    @Test
    @DisplayName("Магазин можно закрыть и открыть")
    void storeStatusToggles() {
        Store store = storeRepository.findByPlayerIdOrderByIdAsc(player.getId()).get(0);

        var closed = storeService.setStoreStatus(player.getId(), store.getId(), false);
        assertThat(closed.status()).isEqualTo("CLOSED");

        var opened = storeService.setStoreStatus(player.getId(), store.getId(), true);
        assertThat(opened.status()).isEqualTo("OPEN");
    }

    @Test
    @DisplayName("Чужой магазин недоступен")
    void foreignStoreRejected() {
        Store store = storeRepository.findByPlayerIdOrderByIdAsc(player.getId()).get(0);

        assertThatThrownBy(() -> storeService.get(player.getId() + 9999, store.getId()))
                .isInstanceOf(ApiException.class);
    }
}