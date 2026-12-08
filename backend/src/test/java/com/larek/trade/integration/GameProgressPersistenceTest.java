package com.larek.trade.integration;

import com.larek.trade.domain.Store;
import com.larek.trade.repository.FinancialTransactionRepository;
import com.larek.trade.repository.SaleRepository;
import com.larek.trade.repository.WarehouseItemRepository;
import com.larek.trade.service.GameTickService;
import com.larek.trade.service.PlayerService;
import com.larek.trade.service.WarehouseService;
import com.larek.trade.support.AbstractIntegrationTest;
import com.larek.trade.web.dto.PositionUpdateRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Сохранение игрового прогресса")
class GameProgressPersistenceTest extends AbstractIntegrationTest {

    @Autowired
    private GameTickService tickService;

    @Autowired
    private PlayerService playerService;

    @Autowired
    private WarehouseService warehouseService;

    @Autowired
    private WarehouseItemRepository warehouseItemRepository;

    @Autowired
    private SaleRepository saleRepository;

    @Autowired
    private FinancialTransactionRepository transactionRepository;

    @Test
    @DisplayName("Состояние игрока читается после записи")
    void stateIsPersisted() {
        Long playerId = player.getId();
        var state = playerService.getState(playerId);

        assertThat(state.player().id()).isEqualTo(playerId);
        assertThat(state.stores()).isNotEmpty();
        assertThat(state.districts()).hasSize(4);
    }

    @Test
    @DisplayName("Позиция игрока в городе сохраняется")
    void positionIsPersisted() {
        Long playerId = player.getId();
        playerService.updatePosition(playerId, new PositionUpdateRequest(12.5, 0.0, -33.5, 1.2, null));

        var reloaded = playerRepository.findById(playerId).orElseThrow();

        assertThat(reloaded.getPositionX()).isEqualByComparingTo("12.50");
        assertThat(reloaded.getPositionZ()).isEqualByComparingTo("-33.50");
    }

    @Test
    @DisplayName("Остатки склада сохраняются между запросами")
    void stockIsPersisted() {
        Store store = storeRepository.findByPlayerIdOrderByIdAsc(player.getId()).get(0);
        var product = productRepository.findByActiveTrueOrderByNameAsc().get(0);

        warehouseService.receive(store.getId(), product, 42, new BigDecimal("15.0000"));

        var warehouse = warehouseService.requireWarehouse(store.getId());
        var item = warehouseItemRepository
                .findByWarehouseIdAndProductId(warehouse.getId(), product.getId()).orElseThrow();

        assertThat(item.getQuantity()).isGreaterThanOrEqualTo(42);
    }

    @Test
    @DisplayName("Игровой день увеличивается и сохраняется")
    void gameDayAdvancesAndPersists() {
        Long playerId = player.getId();
        int before = playerRepository.findById(playerId).orElseThrow().getGameDay();

        tickService.advancePlayer(playerId);

        int after = playerRepository.findById(playerId).orElseThrow().getGameDay();
        assertThat(after).isEqualTo(before + 1);
    }

    @Test
    @DisplayName("История операций и продаж остаётся после тика")
    void historySurvivesTicks() {
        Long playerId = player.getId();
        Store store = storeRepository.findByPlayerIdOrderByIdAsc(playerId).get(0);
        var product = productRepository.findByActiveTrueOrderByNameAsc().get(0);
        warehouseService.receive(store.getId(), product, 80, new BigDecimal("15.0000"));

        tickService.advancePlayer(playerId);

        long sales = saleRepository.findByPlayerIdOrderByOccurredAtDesc(playerId,
                org.springframework.data.domain.PageRequest.of(0, 10)).getTotalElements();
        long transactions = transactionRepository.findByPlayerIdOrderByOccurredAtDesc(playerId,
                org.springframework.data.domain.PageRequest.of(0, 10)).getTotalElements();

        assertThat(sales).isGreaterThan(0);
        assertThat(transactions).isGreaterThan(0);
    }

    @Test
    @DisplayName("Баланс после тика согласован с журналом операций")
    void balanceMatchesJournalAfterTick() {
        Long playerId = player.getId();
        Store store = storeRepository.findByPlayerIdOrderByIdAsc(playerId).get(0);
        var product = productRepository.findByActiveTrueOrderByNameAsc().get(0);
        warehouseService.receive(store.getId(), product, 80, new BigDecimal("15.0000"));

        tickService.advancePlayer(playerId);

        var all = transactionRepository.findByPlayerIdOrderByOccurredAtDesc(playerId,
                org.springframework.data.domain.PageRequest.of(0, 500)).getContent();
        BigDecimal sum = all.stream().map(t -> t.getAmount()).reduce(BigDecimal.ZERO, BigDecimal::add);

        assertThat(playerRepository.findById(playerId).orElseThrow().getBalance())
                .isEqualByComparingTo(sum);
    }
}