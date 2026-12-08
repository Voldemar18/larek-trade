package com.larek.trade.integration;

import com.larek.trade.domain.Store;
import com.larek.trade.exception.ApiException;
import com.larek.trade.exception.InsufficientFundsException;
import com.larek.trade.repository.StoreFixtureRepository;
import com.larek.trade.service.FixtureService;
import com.larek.trade.service.StoreService;
import com.larek.trade.support.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Обстановка магазина")
class FixtureServiceTest extends AbstractIntegrationTest {

    @Autowired
    private FixtureService fixtureService;

    @Autowired
    private StoreService storeService;

    @Autowired
    private StoreFixtureRepository fixtureRepository;

    private Store store;

    @BeforeEach
    void setUp() {
        store = storeRepository.findByPlayerIdOrderByIdAsc(player.getId()).get(0);
    }

    @Test
    @DisplayName("Каталог обстановки содержит все типы предметов")
    void catalogHasAllTypes() {
        var catalog = fixtureService.catalog(player.getId(), store.getId());

        assertThat(catalog).hasSize(6);
        assertThat(catalog).allSatisfy(item -> {
            assertThat(item.price()).isGreaterThan(BigDecimal.ZERO);
            assertThat(item.effect()).isNotBlank();
        });
    }

    @Test
    @DisplayName("Покупка обстановки списывает деньги и сохраняет предмет")
    void buyingFixtureChargesAndPersists() {
        BigDecimal before = playerRepository.findById(player.getId()).orElseThrow().getBalance();

        var dto = fixtureService.buy(player.getId(), store.getId(), "SHELF");

        assertThat(fixtureRepository.countByStoreId(store.getId())).isEqualTo(1);
        assertThat(dto.cost()).isGreaterThan(BigDecimal.ZERO);
        assertThat(playerRepository.findById(player.getId()).orElseThrow().getBalance()).isLessThan(before);
    }

    @Test
    @DisplayName("Полка расширяет лимит ассортимента")
    void shelfExpandsAssortmentLimit() {
        int before = storeService.assortmentLimit(store.getId());

        fixtureService.buy(player.getId(), store.getId(), "SHELF");

        assertThat(storeService.assortmentLimit(store.getId())).isGreaterThan(before);
    }

    @Test
    @DisplayName("Складской стеллаж увеличивает вместимость склада")
    void warehouseRackIncreasesCapacity() {
        int before = storeService.get(player.getId(), store.getId()).warehouseCapacity();

        fixtureService.buy(player.getId(), store.getId(), "WAREHOUSE_RACK");

        assertThat(storeService.get(player.getId(), store.getId()).warehouseCapacity()).isGreaterThan(before);
    }

    @Test
    @DisplayName("Декор и касса повышают привлекательность")
    void decorIncreasesAttractiveness() {
        BigDecimal before = storeService.get(player.getId(), store.getId()).attractiveness();

        fixtureService.buy(player.getId(), store.getId(), "DECOR");

        assertThat(storeService.get(player.getId(), store.getId()).attractiveness()).isGreaterThan(before);
    }

    @Test
    @DisplayName("Цена растёт с каждой покупкой одного типа")
    void priceGrowsWithEachPurchase() {
        var first = fixtureService.catalog(player.getId(), store.getId()).stream()
                .filter(c -> c.type().equals("SHELF")).findFirst().orElseThrow();
        fixtureService.buy(player.getId(), store.getId(), "SHELF");
        var second = fixtureService.catalog(player.getId(), store.getId()).stream()
                .filter(c -> c.type().equals("SHELF")).findFirst().orElseThrow();

        assertThat(second.price()).isGreaterThan(first.price());
        assertThat(second.owned()).isEqualTo(1);
    }

    @Test
    @DisplayName("Продажа обстановки возвращает половину стоимости и снимает эффект")
    void sellingFixtureRefundsAndRemovesEffect() {
        fixtureService.buy(player.getId(), store.getId(), "WAREHOUSE_RACK");
        int capacityWithRack = storeService.get(player.getId(), store.getId()).warehouseCapacity();
        var installed = fixtureService.list(player.getId(), store.getId());
        BigDecimal before = playerRepository.findById(player.getId()).orElseThrow().getBalance();

        fixtureService.sell(player.getId(), store.getId(), installed.get(0).id());

        assertThat(fixtureRepository.countByStoreId(store.getId())).isZero();
        assertThat(storeService.get(player.getId(), store.getId()).warehouseCapacity())
                .isLessThan(capacityWithRack);
        assertThat(playerRepository.findById(player.getId()).orElseThrow().getBalance()).isGreaterThan(before);
    }

    @Test
    @DisplayName("Без денег обстановка не покупается")
    void insufficientFundsRejected() {
        player.setBalance(new BigDecimal("10.00"));
        playerRepository.save(player);

        assertThatThrownBy(() -> fixtureService.buy(player.getId(), store.getId(), "SHELF"))
                .isInstanceOf(InsufficientFundsException.class);
        assertThat(fixtureRepository.countByStoreId(store.getId())).isZero();
    }

    @Test
    @DisplayName("Неизвестный тип обстановки отклоняется")
    void unknownTypeRejected() {
        assertThatThrownBy(() -> fixtureService.buy(player.getId(), store.getId(), "НЕВЕРНЫЙ"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    @DisplayName("Чужой магазин недоступен для обустройства")
    void foreignStoreRejected() {
        assertThatThrownBy(() -> fixtureService.buy(player.getId() + 9999, store.getId(), "SHELF"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    @DisplayName("Предметы встают в последовательные слоты")
    void slotsAreSequential() {
        fixtureService.buy(player.getId(), store.getId(), "SHELF");
        fixtureService.buy(player.getId(), store.getId(), "LIGHT");
        fixtureService.buy(player.getId(), store.getId(), "DECOR");

        var installed = fixtureService.list(player.getId(), store.getId());

        assertThat(installed).hasSize(3);
        assertThat(installed).extracting(f -> f.slotIndex()).containsExactly(0, 1, 2);
    }
}
