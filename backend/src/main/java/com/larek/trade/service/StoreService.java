package com.larek.trade.service;

import com.larek.trade.common.Money;
import com.larek.trade.domain.AutomationSettings;
import com.larek.trade.domain.CityBuilding;
import com.larek.trade.domain.District;
import com.larek.trade.domain.Player;
import com.larek.trade.domain.Product;
import com.larek.trade.domain.Store;
import com.larek.trade.domain.StoreProduct;
import com.larek.trade.domain.StoreUpgrade;
import com.larek.trade.domain.Warehouse;
import com.larek.trade.domain.WarehouseItem;
import com.larek.trade.domain.enums.NotificationSeverity;
import com.larek.trade.domain.enums.StoreStatus;
import com.larek.trade.domain.enums.TransactionType;
import com.larek.trade.domain.enums.UpgradeType;
import com.larek.trade.exception.ApiException;
import com.larek.trade.repository.AutomationSettingsRepository;
import com.larek.trade.repository.CityBuildingRepository;
import com.larek.trade.repository.PlayerRepository;
import com.larek.trade.repository.ProductRepository;
import com.larek.trade.repository.SaleRepository;
import com.larek.trade.repository.StoreProductRepository;
import com.larek.trade.repository.StoreRepository;
import com.larek.trade.repository.StoreUpgradeRepository;
import com.larek.trade.repository.WarehouseItemRepository;
import com.larek.trade.repository.WarehouseRepository;
import com.larek.trade.web.dto.OpenStoreRequest;
import com.larek.trade.web.dto.StoreDto;
import com.larek.trade.web.dto.StoreSlotDto;
import com.larek.trade.web.dto.UpgradeOptionDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Магазины: открытие, улучшения, ассортимент, статус торговой точки.
 */
@Service
@Transactional
public class StoreService {

    private static final Logger log = LoggerFactory.getLogger(StoreService.class);

    /** Базовое число товарных позиций в ассортименте. */
    public static final int BASE_ASSORTMENT_LIMIT = 6;
    /** Прирост ассортимента за улучшение ASSORTMENT. */
    public static final int ASSORTMENT_PER_UPGRADE = 3;

    private static final List<String> STARTER_SKUS = List.of(
            "FOOD-BREAD", "FOOD-MILK", "DRINK-WATER", "DRINK-COLA", "FOOD-CHIPS");

    private final StoreRepository storeRepository;
    private final CityBuildingRepository buildingRepository;
    private final PlayerRepository playerRepository;
    private final ProductRepository productRepository;
    private final StoreProductRepository storeProductRepository;
    private final StoreUpgradeRepository upgradeRepository;
    private final AutomationSettingsRepository automationRepository;
    private final WarehouseRepository warehouseRepository;
    private final WarehouseItemRepository warehouseItemRepository;
    private final SaleRepository saleRepository;
    private final WarehouseService warehouseService;
    private final FinanceService financeService;
    private final NotificationService notificationService;
    private final ProgressService progressService;
    private final FixtureService fixtureService;

    public StoreService(StoreRepository storeRepository,
                        CityBuildingRepository buildingRepository,
                        PlayerRepository playerRepository,
                        ProductRepository productRepository,
                        StoreProductRepository storeProductRepository,
                        StoreUpgradeRepository upgradeRepository,
                        AutomationSettingsRepository automationRepository,
                        WarehouseRepository warehouseRepository,
                        WarehouseItemRepository warehouseItemRepository,
                        SaleRepository saleRepository,
                        WarehouseService warehouseService,
                        FinanceService financeService,
                        NotificationService notificationService,
                        ProgressService progressService,
                        FixtureService fixtureService) {
        this.storeRepository = storeRepository;
        this.buildingRepository = buildingRepository;
        this.playerRepository = playerRepository;
        this.productRepository = productRepository;
        this.storeProductRepository = storeProductRepository;
        this.upgradeRepository = upgradeRepository;
        this.automationRepository = automationRepository;
        this.warehouseRepository = warehouseRepository;
        this.warehouseItemRepository = warehouseItemRepository;
        this.saleRepository = saleRepository;
        this.warehouseService = warehouseService;
        this.financeService = financeService;
        this.notificationService = notificationService;
        this.progressService = progressService;
        this.fixtureService = fixtureService;
    }

    @Transactional(readOnly = true)
    public List<StoreDto> list(Long playerId) {
        return storeRepository.findByPlayerIdOrderByIdAsc(playerId).stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public StoreDto get(Long playerId, Long storeId) {
        return toDto(requireOwnedStore(playerId, storeId));
    }

    @Transactional(readOnly = true)
    public Store requireOwnedStore(Long playerId, Long storeId) {
        return storeRepository.findByIdAndPlayerId(storeId, playerId)
                .orElseThrow(() -> ApiException.notFound("STORE_NOT_FOUND", "Магазин не найден"));
    }

    /**
     * Стоимость открытия: базовая цена района растёт с каждым уже открытым магазином.
     */
    public BigDecimal openingCostFor(District district, long existingStores) {
        double growth = 1.0 + GameConstants.OPENING_COST_GROWTH * existingStores;
        return GameConstants.BASE_OPENING_COST
                .multiply(district.getOpeningCostMultiplier())
                .multiply(BigDecimal.valueOf(growth))
                .setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal dailyRentFor(District district, int level) {
        double growth = 1.0 + GameConstants.RENT_LEVEL_GROWTH * Math.max(0, level - 1);
        return GameConstants.BASE_DAILY_RENT
                .multiply(district.getRentMultiplier())
                .multiply(BigDecimal.valueOf(growth))
                .setScale(2, RoundingMode.HALF_UP);
    }

    public StoreDto openStore(Long playerId, OpenStoreRequest request) {
        Player player = playerRepository.findByIdForUpdate(playerId)
                .orElseThrow(() -> ApiException.notFound("PLAYER_NOT_FOUND", "Игрок не найден"));
        CityBuilding building = buildingRepository.findById(request.buildingId())
                .orElseThrow(() -> ApiException.notFound("BUILDING_NOT_FOUND", "Помещение не найдено"));
        if (!building.isBusinessSlot()) {
            throw ApiException.badRequest("NOT_A_SLOT", "В этом помещении нельзя открыть магазин");
        }
        if (storeRepository.existsByBuildingId(building.getId())) {
            throw ApiException.conflict("SLOT_OCCUPIED", "Помещение уже занято магазином");
        }

        long existing = storeRepository.countByPlayerId(playerId);
        BigDecimal price = openingCostFor(building.getDistrict(), existing);
        financeService.debit(player, null, TransactionType.STORE_OPENING, price,
                "BUILDING", building.getId(), "Открытие магазина в районе " + building.getDistrict().getName(),
                player.getGameDay());

        String name = request.name() == null || request.name().isBlank()
                ? defaultStoreName(building)
                : request.name().trim();

        Store store = createStoreShell(player, building.getDistrict(), building, name, price);
        createDefaultAssortment(store);
        progressService.registerStoreOpened(player);
        notificationService.notify(player, store, NotificationSeverity.SUCCESS, "STORE_OPENED",
                "Магазин «" + name + "» открыт в районе " + building.getDistrict().getName()
                        + " за " + price + " ₽", player.getGameDay());
        log.info("Store {} opened by player {} in district {}", name, playerId, building.getDistrict().getCode());
        return toDto(store);
    }

    /**
     * Стартовый ларёк выдаётся бесплатно вместе с небольшим запасом товара.
     */
    public Store createStarterStore(Player player) {
        List<CityBuilding> slots = buildingRepository.findAllByOrderByIdAsc().stream()
                .filter(CityBuilding::isBusinessSlot)
                .filter(b -> !storeRepository.existsByBuildingId(b.getId()))
                .sorted(Comparator
                        .comparing((CityBuilding b) -> b.getDistrict().getCode().equals("OLDTOWN") ? 0 : 1)
                        .thenComparing(b -> b.getSlotPrice() == null ? BigDecimal.ZERO : b.getSlotPrice()))
                .toList();
        if (slots.isEmpty()) {
            throw ApiException.conflict("NO_SLOTS", "В городе не осталось свободных помещений");
        }
        CityBuilding building = slots.get(0);
        Store store = createStoreShell(player, building.getDistrict(), building, "Стартовый ларёк", Money.zero());

        for (String sku : STARTER_SKUS) {
            productRepository.findAllByOrderByNameAsc().stream()
                    .filter(p -> p.getSku().equals(sku))
                    .findFirst()
                    .ifPresent(product -> {
                        addAssortmentEntry(store, product, product.getRetailPrice());
                        WarehouseItem item = warehouseService.ensureItem(store.getId(), product);
                        int initial = 12;
                        item.setQuantity(initial);
                        item.setAvgCost(Money.cost(product.getPurchasePrice()));
                        item.setMinStock(4);
                        item.setMaxStock(40);
                        item.setLastRestockAt(Instant.now());
                        warehouseItemRepository.save(item);
                    });
        }
        return store;
    }

    private Store createStoreShell(Player player, District district, CityBuilding building, String name,
                                   BigDecimal openingCost) {
        Store store = new Store();
        store.setPlayer(player);
        store.setDistrict(district);
        store.setBuilding(building);
        store.setName(name);
        store.setLevel(1);
        store.setStatus(StoreStatus.OPEN);
        store.setRent(dailyRentFor(district, 1));
        store.setWarehouseCapacity(GameConstants.BASE_WAREHOUSE_CAPACITY);
        store.setAttractiveness(BigDecimal.valueOf(GameConstants.BASE_ATTRACTIVENESS));
        store.setOpeningCost(openingCost);
        store.setOpenedAt(Instant.now());
        store.setGameDayOpened(player.getGameDay());
        Store saved = storeRepository.save(store);

        warehouseService.createWarehouse(saved, GameConstants.BASE_WAREHOUSE_CAPACITY);

        AutomationSettings settings = new AutomationSettings();
        settings.setStore(saved);
        settings.setEnabled(false);
        settings.setBudgetLimit(BigDecimal.ZERO);
        settings.setOrderMultiplier(BigDecimal.valueOf(1.5));
        settings.setUpdatedAt(Instant.now());
        automationRepository.save(settings);
        return saved;
    }

    private String defaultStoreName(CityBuilding building) {
        return "Магазин «" + building.getDistrict().getName() + "»";
    }

    /**
     * Начальный ассортимент подбирается под предпочтения района.
     */
    private void createDefaultAssortment(Store store) {
        District district = store.getDistrict();
        List<Product> products = productRepository.findByActiveTrueOrderByNameAsc().stream()
                .sorted(Comparator.comparingDouble((Product p) ->
                                -(district.preferenceWeight(p.getCategory().getCode()) * p.getBaseDemand().doubleValue()))
                        .thenComparing(Product::getName))
                .limit(BASE_ASSORTMENT_LIMIT)
                .toList();
        products.forEach(p -> addAssortmentEntry(store, p, p.getRetailPrice()));
    }

    public void addAssortmentEntry(Store store, Product product, BigDecimal sellingPrice) {
        StoreProduct sp = storeProductRepository.findByStoreIdAndProductId(store.getId(), product.getId())
                .orElseGet(() -> {
                    StoreProduct created = new StoreProduct();
                    created.setStore(store);
                    created.setProduct(product);
                    return created;
                });
        sp.setSellingPrice(Money.of(sellingPrice == null ? product.getRetailPrice() : sellingPrice));
        sp.setActive(true);
        storeProductRepository.save(sp);
        warehouseService.ensureItem(store.getId(), product);
    }

    /**
     * Лимит ассортимента: база + улучшения + обстановка зала (стеллажи и касса).
     */
    public int assortmentLimit(Long storeId) {
        int upgrades = upgradeRepository.countByStoreIdAndType(storeId, UpgradeType.ASSORTMENT);
        return BASE_ASSORTMENT_LIMIT + upgrades * ASSORTMENT_PER_UPGRADE + fixtureService.assortmentBonus(storeId);
    }

    @Transactional(readOnly = true)
    public long activeAssortmentCount(Long storeId) {
        return storeProductRepository.countActive(storeId);
    }

    public StoreDto addToAssortment(Long playerId, Long storeId, Long productId, BigDecimal sellingPrice,
                                    Boolean active) {
        Store store = requireOwnedStore(playerId, storeId);
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> ApiException.notFound("PRODUCT_NOT_FOUND", "Товар не найден"));
        StoreProduct existing = storeProductRepository.findByStoreIdAndProductId(storeId, productId).orElse(null);
        if (existing == null) {
            long activeCount = storeProductRepository.countActive(storeId);
            if (activeCount >= assortmentLimit(storeId)) {
                throw ApiException.conflict("ASSORTMENT_LIMIT",
                        "Ассортимент заполнен (" + activeCount + "). Улучшите ассортимент, чтобы добавить товар.");
            }
        }
        if (sellingPrice != null && sellingPrice.signum() <= 0) {
            throw ApiException.badRequest("INVALID_PRICE", "Цена должна быть положительной");
        }
        addAssortmentEntry(store, product, sellingPrice == null ? product.getRetailPrice() : sellingPrice);
        if (existing != null && active != null) {
            existing.setActive(active);
            storeProductRepository.save(existing);
        }
        return toDto(store);
    }

    public StoreDto setStoreStatus(Long playerId, Long storeId, boolean open) {
        Store store = requireOwnedStore(playerId, storeId);
        store.setStatus(open ? StoreStatus.OPEN : StoreStatus.CLOSED);
        storeRepository.save(store);
        return toDto(store);
    }

    @Transactional(readOnly = true)
    public List<UpgradeOptionDto> upgradeOptions(Long playerId, Long storeId) {
        Store store = requireOwnedStore(playerId, storeId);
        Player player = playerRepository.findById(playerId).orElseThrow();
        List<UpgradeOptionDto> options = new ArrayList<>();
        for (UpgradeType type : UpgradeType.values()) {
            int current = upgradeRepository.countByStoreIdAndType(storeId, type);
            int next = current + 1;
            boolean maxed = next > 5;
            BigDecimal cost = maxed ? BigDecimal.ZERO
                    : GameConstants.upgradeCost(type.name(), next, store.getDistrict().getOpeningCostMultiplier());
            options.add(new UpgradeOptionDto(type.name(), title(type), description(type),
                    current, maxed ? current : next, cost,
                    !maxed && player.getBalance().compareTo(cost) >= 0, maxed, effect(type, next)));
        }
        return options;
    }

    public StoreDto applyUpgrade(Long playerId, Long storeId, String typeName) {
        Store store = requireOwnedStore(playerId, storeId);
        Player player = playerRepository.findByIdForUpdate(playerId)
                .orElseThrow(() -> ApiException.notFound("PLAYER_NOT_FOUND", "Игрок не найден"));
        UpgradeType type;
        try {
            type = UpgradeType.valueOf(typeName);
        } catch (IllegalArgumentException ex) {
            throw ApiException.badRequest("UNKNOWN_UPGRADE", "Неизвестный тип улучшения: " + typeName);
        }
        int current = upgradeRepository.countByStoreIdAndType(storeId, type);
        int next = current + 1;
        if (next > 5) {
            throw ApiException.conflict("MAX_LEVEL", "Достигнут максимальный уровень улучшения");
        }
        BigDecimal cost = GameConstants.upgradeCost(type.name(), next,
                store.getDistrict().getOpeningCostMultiplier());
        financeService.debit(player, store, TransactionType.UPGRADE_EXPENSE, cost,
                "STORE", store.getId(), "Улучшение «" + title(type) + "» до уровня " + next, player.getGameDay());

        applyUpgradeEffect(store, type, next);

        StoreUpgrade upgrade = new StoreUpgrade();
        upgrade.setStore(store);
        upgrade.setType(type);
        upgrade.setLevelFrom(current);
        upgrade.setLevelTo(next);
        upgrade.setCost(cost);
        upgrade.setGameDay(player.getGameDay());
        upgrade.setAppliedAt(Instant.now());
        upgradeRepository.save(upgrade);

        store.setLevel(store.getLevel() + 1);
        store.setRent(dailyRentFor(store.getDistrict(), store.getLevel()));
        storeRepository.save(store);
        progressService.registerUpgrade(player);
        notificationService.notify(player, store, NotificationSeverity.SUCCESS, "STORE_UPGRADED",
                "Магазин «" + store.getName() + "»: «" + title(type) + "» уровень " + next + " за " + cost + " ₽",
                player.getGameDay());
        return toDto(store);
    }

    private void applyUpgradeEffect(Store store, UpgradeType type, int level) {
        switch (type) {
            case WAREHOUSE -> {
                int newCapacity = GameConstants.BASE_WAREHOUSE_CAPACITY
                        + GameConstants.WAREHOUSE_CAPACITY_PER_LEVEL * level;
                store.setWarehouseCapacity(newCapacity);
                warehouseRepository.findByStoreId(store.getId()).ifPresent(w -> {
                    w.setCapacity(newCapacity);
                    warehouseRepository.save(w);
                });
            }
            case SHOWROOM -> store.setAttractiveness(
                    BigDecimal.valueOf(GameConstants.BASE_ATTRACTIVENESS + 0.10 * level)
                            .setScale(3, RoundingMode.HALF_UP));
            default -> {
                // ASSORTMENT и AUTOMATION учитываются расчётом уровня при выдаче опций.
            }
        }
    }

    public static String title(UpgradeType type) {
        return switch (type) {
            case WAREHOUSE -> "Расширение склада";
            case SHOWROOM -> "Ремонт и витрины";
            case ASSORTMENT -> "Расширение ассортимента";
            case AUTOMATION -> "Автоматизация";
        };
    }

    public static String description(UpgradeType type) {
        return switch (type) {
            case WAREHOUSE -> "Увеличивает вместимость склада магазина";
            case SHOWROOM -> "Повышает привлекательность и поток покупателей";
            case ASSORTMENT -> "Позволяет держать больше товарных позиций";
            case AUTOMATION -> "Снижает стоимость доставки при автозакупках";
        };
    }

    public static String effect(UpgradeType type, int level) {
        return switch (type) {
            case WAREHOUSE -> "+" + (GameConstants.WAREHOUSE_CAPACITY_PER_LEVEL * level) + " ед. вместимости";
            case SHOWROOM -> "+" + Math.round(10 * level) + "% привлекательности";
            case ASSORTMENT -> "+" + (ASSORTMENT_PER_UPGRADE * level) + " товарных позиций";
            case AUTOMATION -> "−" + Math.min(50, 5 * level) + "% к стоимости доставки";
        };
    }

    @Transactional(readOnly = true)
    public List<StoreSlotDto> slots(String districtCode) {
        return buildingRepository.findAllByOrderByIdAsc().stream()
                .filter(CityBuilding::isBusinessSlot)
                .filter(b -> districtCode == null || b.getDistrict().getCode().equalsIgnoreCase(districtCode))
                .map(b -> {
                    boolean occupied = storeRepository.existsByBuildingId(b.getId());
                    return new StoreSlotDto(b.getId(), b.getDistrict().getCode(), b.getDistrict().getName(),
                            defaultStoreName(b),
                            b.getSlotPrice() == null ? BigDecimal.ZERO : b.getSlotPrice(),
                            !occupied, b.getX().doubleValue(), b.getZ().doubleValue(),
                            b.getDistrict().getFootTraffic());
                })
                .toList();
    }

    private int fixtureRepositoryCount(Long storeId) {
        return fixtureService.count(storeId);
    }
    public StoreDto toDto(Store store) {
        Long warehouseStoreId = store.getId();
        int stockUnits = (int) warehouseService.totalUnits(warehouseStoreId);
        int lowStock = warehouseService.lowStock(warehouseStoreId).size();
        int products = (int) storeProductRepository.countActive(warehouseStoreId);
        BigDecimal revenueToday = Money.of(saleRepository.revenueForStoreOnDay(warehouseStoreId,
                store.getPlayer().getGameDay()));
        BigDecimal revenueTotal = Money.of(saleRepository.totalRevenueForStore(warehouseStoreId));
        boolean automation = automationRepository.findByStoreId(warehouseStoreId)
                .map(AutomationSettings::isEnabled)
                .orElse(false);

        return new StoreDto(store.getId(), store.getName(), store.getLevel(), store.getStatus().name(),
                store.getDistrict().getId(), store.getDistrict().getCode(), store.getDistrict().getName(),
                Money.of(store.getRent()), store.getWarehouseCapacity(), stockUnits,
                store.getAttractiveness(), Money.of(store.getOpeningCost()), store.getGameDayOpened(),
                store.getBuilding() != null ? store.getBuilding().getId() : null,
                store.getBuilding() != null ? store.getBuilding().getX().doubleValue() : 0,
                store.getBuilding() != null ? store.getBuilding().getZ().doubleValue() : 0,
                revenueToday, revenueTotal, products, lowStock, automation,
                fixtureRepositoryCount(store.getId()), assortmentLimit(store.getId()),
                store.getBuilding() != null ? store.getBuilding().getColor() : "#66d9a3");
    }
}