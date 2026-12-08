package com.larek.trade.service;

import com.larek.trade.common.Money;
import com.larek.trade.domain.Player;
import com.larek.trade.domain.Store;
import com.larek.trade.domain.StoreFixture;
import com.larek.trade.domain.enums.FixtureType;
import com.larek.trade.domain.enums.NotificationSeverity;
import com.larek.trade.domain.enums.TransactionType;
import com.larek.trade.exception.ApiException;
import com.larek.trade.repository.PlayerRepository;
import com.larek.trade.repository.StoreFixtureRepository;
import com.larek.trade.repository.StoreRepository;
import com.larek.trade.repository.WarehouseRepository;
import com.larek.trade.web.dto.FixtureCatalogItemDto;
import com.larek.trade.web.dto.FixtureDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Обустройство магазина изнутри: покупка и продажа предметов обстановки.
 *
 * Каждый предмет сразу влияет на экономику магазина: полки расширяют ассортимент,
 * стеллажи и холодильники добавляют место на складе, касса, свет и декор повышают
 * привлекательность. При продаже эффект аккуратно снимается.
 */
@Service
@Transactional
public class FixtureService {

    private static final Logger log = LoggerFactory.getLogger(FixtureService.class);

    /** Доля стоимости, возвращаемая при продаже предмета. */
    private static final BigDecimal RESALE_RATE = new BigDecimal("0.5");

    /** Максимум предметов обстановки в одном магазине. */
    public static final int MAX_FIXTURES = 40;

    private final StoreFixtureRepository fixtureRepository;
    private final StoreRepository storeRepository;
    private final PlayerRepository playerRepository;
    private final WarehouseRepository warehouseRepository;
    private final FinanceService financeService;
    private final NotificationService notificationService;

    public FixtureService(StoreFixtureRepository fixtureRepository,
                          StoreRepository storeRepository,
                          PlayerRepository playerRepository,
                          WarehouseRepository warehouseRepository,
                          FinanceService financeService,
                          NotificationService notificationService) {
        this.fixtureRepository = fixtureRepository;
        this.storeRepository = storeRepository;
        this.playerRepository = playerRepository;
        this.warehouseRepository = warehouseRepository;
        this.financeService = financeService;
        this.notificationService = notificationService;
    }

    /**
     * Каталог обстановки с ценами для конкретного магазина.
     */
    @Transactional(readOnly = true)
    public List<FixtureCatalogItemDto> catalog(Long playerId, Long storeId) {
        Store store = requireStore(playerId, storeId);
        List<FixtureCatalogItemDto> items = new ArrayList<>();
        for (FixtureType type : FixtureType.values()) {
            int owned = fixtureRepository.countByStoreIdAndType(storeId, type);
            BigDecimal price = type.priceFor(owned);
            items.add(new FixtureCatalogItemDto(type.name(), type.getTitle(), type.getDescription(),
                    price, owned, type.getAssortmentBonus(), type.getAttractivenessBonus(),
                    type.getCapacityBonus(), effectText(type), describeEffect(type, owned)));
        }
        return items;
    }

    /** Количество установленной обстановки (без проверки владельца). */
    @Transactional(readOnly = true)
    public int count(Long storeId) {
        return fixtureRepository.countByStoreId(storeId);
    }

    @Transactional(readOnly = true)
    public List<FixtureDto> list(Long playerId, Long storeId) {
        requireStore(playerId, storeId);
        return fixtureRepository.findByStoreIdOrderBySlotIndexAsc(storeId).stream()
                .map(this::toDto)
                .toList();
    }

    /**
     * Покупка предмета обстановки. Предмет встаёт в следующую свободную ячейку зала.
     */
    public FixtureDto buy(Long playerId, Long storeId, String typeName) {
        Store store = requireStore(playerId, storeId);
        Player player = playerRepository.findByIdForUpdate(playerId)
                .orElseThrow(() -> ApiException.notFound("PLAYER_NOT_FOUND", "Игрок не найден"));

        FixtureType type;
        try {
            type = FixtureType.valueOf(typeName.toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw ApiException.badRequest("UNKNOWN_FIXTURE", "Неизвестный предмет обстановки: " + typeName);
        }

        int total = fixtureRepository.countByStoreId(storeId);
        if (total >= MAX_FIXTURES) {
            throw ApiException.conflict("FIXTURE_LIMIT",
                    "В магазине уже максимум обстановки (" + MAX_FIXTURES + "). Продайте лишнее.");
        }

        int owned = fixtureRepository.countByStoreIdAndType(storeId, type);
        BigDecimal price = type.priceFor(owned);
        financeService.debit(player, store, TransactionType.UPGRADE_EXPENSE, price,
                "FIXTURE", store.getId(),
                "Обстановка магазина «" + store.getName() + "»: " + type.getTitle(), player.getGameDay());

        StoreFixture fixture = new StoreFixture();
        fixture.setStore(store);
        fixture.setType(type);
        fixture.setSlotIndex(nextFreeSlot(storeId));
        fixture.setCost(price);
        fixture.setGameDay(player.getGameDay());
        StoreFixture saved = fixtureRepository.save(fixture);

        applyEffect(store, type);
        storeRepository.save(store);
        syncWarehouseCapacity(store);

        notificationService.notify(player, store, NotificationSeverity.SUCCESS, "FIXTURE_BOUGHT",
                "«" + store.getName() + "»: установлено «" + type.getTitle() + "» за " + price + " ₽",
                player.getGameDay());
        log.info("Store {} fixture {} bought for {}", storeId, type, price);
        return toDto(saved);
    }

    /**
     * Продажа предмета: возвращает половину стоимости и снимает эффект.
     */
    public void sell(Long playerId, Long storeId, Long fixtureId) {
        Store store = requireStore(playerId, storeId);
        Player player = playerRepository.findByIdForUpdate(playerId)
                .orElseThrow(() -> ApiException.notFound("PLAYER_NOT_FOUND", "Игрок не найден"));
        StoreFixture fixture = fixtureRepository.findById(fixtureId)
                .orElseThrow(() -> ApiException.notFound("FIXTURE_NOT_FOUND", "Предмет обстановки не найден"));
        if (!fixture.getStore().getId().equals(storeId)) {
            throw ApiException.notFound("FIXTURE_NOT_FOUND", "Предмет не принадлежит этому магазину");
        }

        BigDecimal refund = Money.of(fixture.getCost().multiply(RESALE_RATE));
        if (refund.signum() > 0) {
            financeService.credit(player, store, TransactionType.ADJUSTMENT, refund,
                    "FIXTURE", fixtureId,
                    "Продажа обстановки «" + fixture.getType().getTitle() + "»", player.getGameDay());
        }
        fixtureRepository.delete(fixture);
        removeEffect(store, fixture.getType());
        storeRepository.save(store);
        syncWarehouseCapacity(store);

        notificationService.notify(player, store, NotificationSeverity.INFO, "FIXTURE_SOLD",
                "«" + store.getName() + "»: продано «" + fixture.getType().getTitle()
                        + "», возврат " + refund + " ₽", player.getGameDay());
    }

    /**
     * Суммарный бонус к ассортименту от всей обстановки магазина.
     */
    @Transactional(readOnly = true)
    public int assortmentBonus(Long storeId) {
        return fixtureRepository.findByStoreIdOrderBySlotIndexAsc(storeId).stream()
                .mapToInt(f -> f.getType().getAssortmentBonus())
                .sum();
    }

    private int nextFreeSlot(Long storeId) {
        List<StoreFixture> fixtures = fixtureRepository.findByStoreIdOrderBySlotIndexAsc(storeId);
        int slot = 0;
        for (StoreFixture fixture : fixtures) {
            if (fixture.getSlotIndex() != slot) {
                return slot;
            }
            slot++;
        }
        return slot;
    }

    private void applyEffect(Store store, FixtureType type) {
        if (type.getAttractivenessBonus() != 0) {
            store.setAttractiveness(store.getAttractiveness()
                    .add(BigDecimal.valueOf(type.getAttractivenessBonus()))
                    .setScale(3, RoundingMode.HALF_UP));
        }
        if (type.getCapacityBonus() != 0) {
            store.setWarehouseCapacity(store.getWarehouseCapacity() + type.getCapacityBonus());
        }
    }

    private void removeEffect(Store store, FixtureType type) {
        if (type.getAttractivenessBonus() != 0) {
            BigDecimal updated = store.getAttractiveness()
                    .subtract(BigDecimal.valueOf(type.getAttractivenessBonus()))
                    .setScale(3, RoundingMode.HALF_UP);
            store.setAttractiveness(updated.signum() < 0 ? BigDecimal.valueOf(0.5) : updated);
        }
        if (type.getCapacityBonus() != 0) {
            int capacity = Math.max(GameConstants.BASE_WAREHOUSE_CAPACITY,
                    store.getWarehouseCapacity() - type.getCapacityBonus());
            store.setWarehouseCapacity(capacity);
        }
    }

    private void syncWarehouseCapacity(Store store) {
        warehouseRepository.findByStoreId(store.getId()).ifPresent(warehouse -> {
            warehouse.setCapacity(store.getWarehouseCapacity());
            warehouseRepository.save(warehouse);
        });
    }

    private Store requireStore(Long playerId, Long storeId) {
        return storeRepository.findByIdAndPlayerId(storeId, playerId)
                .orElseThrow(() -> ApiException.notFound("STORE_NOT_FOUND", "Магазин не найден"));
    }

    private String effectText(FixtureType type) {
        List<String> parts = new ArrayList<>();
        if (type.getAssortmentBonus() > 0) {
            parts.add("+" + type.getAssortmentBonus() + " позиций в ассортименте");
        }
        if (type.getAttractivenessBonus() > 0) {
            parts.add("+" + Math.round(type.getAttractivenessBonus() * 100) + "% привлекательности");
        }
        if (type.getCapacityBonus() > 0) {
            parts.add("+" + type.getCapacityBonus() + " ед. склада");
        }
        return String.join(", ", parts);
    }

    private String describeEffect(FixtureType type, int owned) {
        return owned == 0 ? "Ещё не установлено" : "Установлено: " + owned;
    }

    private FixtureDto toDto(StoreFixture fixture) {
        return new FixtureDto(fixture.getId(), fixture.getType().name(), fixture.getType().getTitle(),
                fixture.getSlotIndex(), Money.of(fixture.getCost()),
                Money.of(fixture.getCost().multiply(RESALE_RATE)), fixture.getGameDay());
    }
}