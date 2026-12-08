package com.larek.trade.service;

import com.larek.trade.common.Money;
import com.larek.trade.domain.AutomationSettings;
import com.larek.trade.domain.Player;
import com.larek.trade.domain.Store;
import com.larek.trade.domain.StoreProduct;
import com.larek.trade.domain.Supplier;
import com.larek.trade.domain.SupplierOffer;
import com.larek.trade.domain.WarehouseItem;
import com.larek.trade.domain.enums.NotificationSeverity;
import com.larek.trade.domain.enums.UpgradeType;
import com.larek.trade.exception.ApiException;
import com.larek.trade.repository.AutomationSettingsRepository;
import com.larek.trade.repository.PlayerRepository;
import com.larek.trade.repository.StoreProductRepository;
import com.larek.trade.repository.StoreRepository;
import com.larek.trade.repository.StoreUpgradeRepository;
import com.larek.trade.repository.WarehouseRepository;
import com.larek.trade.web.dto.AutomationDto;
import com.larek.trade.web.dto.CreateSupplyRequest;
import com.larek.trade.web.dto.UpdateAutomationRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Автоматические закупки. Для каждой позиции, у которой остаток упал до
 * минимального, формируется заказ у самого дешёвого поставщика.
 *
 * Правила (объяснимы и покрыты тестами):
 *  1. Заказываем только позиции из активного ассортимента.
 *  2. Целевой остаток = maxStock, но не меньше minStock * orderMultiplier.
 *  3. Количество = целевой остаток − текущий остаток.
 *  4. Сумма закупки не превышает budgetLimit и свободные деньги игрока.
 *  5. Если сумма меньше минимального заказа поставщика — закупка не оформляется,
 *     игрок получает уведомление.
 */
@Service
@Transactional
public class AutomationService {

    private static final Logger log = LoggerFactory.getLogger(AutomationService.class);

    private final AutomationSettingsRepository settingsRepository;
    private final StoreRepository storeRepository;
    private final StoreProductRepository storeProductRepository;
    private final WarehouseRepository warehouseRepository;
    private final StoreUpgradeRepository upgradeRepository;
    private final PlayerRepository playerRepository;
    private final WarehouseService warehouseService;
    private final SupplierService supplierService;
    private final SupplyService supplyService;
    private final NotificationService notificationService;
    private final org.springframework.transaction.support.TransactionTemplate transactionTemplate;

    public AutomationService(AutomationSettingsRepository settingsRepository,
                             StoreRepository storeRepository,
                             StoreProductRepository storeProductRepository,
                             WarehouseRepository warehouseRepository,
                             StoreUpgradeRepository upgradeRepository,
                             PlayerRepository playerRepository,
                             WarehouseService warehouseService,
                             SupplierService supplierService,
                             SupplyService supplyService,
                             NotificationService notificationService,
                             org.springframework.transaction.PlatformTransactionManager transactionManager) {
        this.settingsRepository = settingsRepository;
        this.storeRepository = storeRepository;
        this.storeProductRepository = storeProductRepository;
        this.warehouseRepository = warehouseRepository;
        this.upgradeRepository = upgradeRepository;
        this.playerRepository = playerRepository;
        this.warehouseService = warehouseService;
        this.supplierService = supplierService;
        this.supplyService = supplyService;
        this.notificationService = notificationService;
        this.transactionTemplate = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        this.transactionTemplate.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional(readOnly = true)
    public AutomationDto get(Long playerId, Long storeId) {
        Store store = storeRepository.findByIdAndPlayerId(storeId, playerId)
                .orElseThrow(() -> ApiException.notFound("STORE_NOT_FOUND", "Магазин не найден"));
        AutomationSettings settings = settingsRepository.findByStoreId(storeId)
                .orElseGet(() -> defaults(store));
        List<AutomationDto.LowStockDto> alerts = warehouseService.lowStock(storeId).stream()
                .map(i -> new AutomationDto.LowStockDto(i.getProduct().getId(), i.getProduct().getName(),
                        i.getQuantity(), i.getMinStock(), i.getMaxStock()))
                .toList();
        BigDecimal estimate = estimateRestockCost(store, settings);
        return new AutomationDto(storeId, settings.isEnabled(), Money.of(settings.getBudgetLimit()),
                settings.getOrderMultiplier(), settings.isAutoTransfer(), alerts.size(), estimate, alerts);
    }

    public AutomationDto update(Long playerId, Long storeId, UpdateAutomationRequest request) {
        Store store = storeRepository.findByIdAndPlayerId(storeId, playerId)
                .orElseThrow(() -> ApiException.notFound("STORE_NOT_FOUND", "Магазин не найден"));
        AutomationSettings settings = settingsRepository.findByStoreId(storeId)
                .orElseGet(() -> defaults(store));
        settings.setEnabled(Boolean.TRUE.equals(request.enabled()));
        settings.setBudgetLimit(Money.of(request.budgetLimit()));
        settings.setOrderMultiplier(request.orderMultiplier());
        settings.setAutoTransfer(Boolean.TRUE.equals(request.autoTransfer()));
        settings.setUpdatedAt(Instant.now());
        settingsRepository.save(settings);
        return get(playerId, storeId);
    }

    private AutomationSettings defaults(Store store) {
        AutomationSettings settings = new AutomationSettings();
        settings.setStore(store);
        settings.setEnabled(false);
        settings.setBudgetLimit(BigDecimal.ZERO);
        settings.setOrderMultiplier(BigDecimal.valueOf(1.5));
        settings.setUpdatedAt(Instant.now());
        return settings;
    }

    /**
     * Расчёт потребности в закупке: позиция -> (поставщик, количество, цена).
     */
    public RestockPlan planRestock(Store store, AutomationSettings settings) {
        var warehouse = warehouseRepository.findByStoreId(store.getId()).orElse(null);
        if (warehouse == null) {
            return RestockPlan.empty();
        }
        Map<Long, StoreProduct> assortment = new LinkedHashMap<>();
        storeProductRepository.findByStoreIdAndActiveTrue(store.getId())
                .forEach(sp -> assortment.put(sp.getProduct().getId(), sp));

        Map<Long, WarehouseItem> stock = new LinkedHashMap<>();
        for (WarehouseItem item : warehouseService.lowStock(store.getId())) {
            stock.put(item.getProduct().getId(), item);
        }

        Map<Supplier, List<CreateSupplyRequest.Line>> bySupplier = new LinkedHashMap<>();
        Map<Long, BigDecimal> supplierGoodsCost = new LinkedHashMap<>();
        BigDecimal total = BigDecimal.ZERO;

        for (Map.Entry<Long, WarehouseItem> entry : stock.entrySet()) {
            Long productId = entry.getKey();
            WarehouseItem item = entry.getValue();
            if (!assortment.containsKey(productId)) {
                continue;
            }
            Optional<SupplierOffer> cheapest = supplierService.cheapestOffer(productId);
            if (cheapest.isEmpty()) {
                continue;
            }
            SupplierOffer offer = cheapest.get();
            int target = Math.max(item.getMaxStock(),
                    (int) Math.ceil(item.getMinStock() * settings.getOrderMultiplier().doubleValue()));
            int need = target - item.getQuantity();
            if (need <= 0) {
                continue;
            }
            int quantity = Math.max(need, offer.getMinQuantity());
            BigDecimal lineTotal = Money.multiply(offer.getUnitPrice(), quantity);
            Supplier supplier = offer.getSupplier();
            bySupplier.computeIfAbsent(supplier, s -> new ArrayList<>())
                    .add(new CreateSupplyRequest.Line(productId, quantity));
            supplierGoodsCost.merge(supplier.getId(), lineTotal, BigDecimal::add);
            total = total.add(lineTotal);
        }
        return new RestockPlan(bySupplier, supplierGoodsCost, Money.of(total));
    }

    public BigDecimal estimateRestockCost(Store store, AutomationSettings settings) {
        return planRestock(store, settings).total();
    }

    /**
     * Выполнение автозакупки для одного магазина. Возвращает число оформленных поставок.
     */
    public int runForStore(Store store, Player player) {
        AutomationSettings settings = settingsRepository.findByStoreId(store.getId()).orElse(null);
        if (settings == null || !settings.isEnabled()) {
            return 0;
        }
        RestockPlan plan = planRestock(store, settings);
        if (plan.bySupplier().isEmpty()) {
            return 0;
        }
        int deliveryDiscountPercent = Math.min(50,
                5 * upgradeRepository.countByStoreIdAndType(store.getId(), UpgradeType.AUTOMATION));

        BigDecimal budget = settings.getBudgetLimit().signum() > 0
                ? settings.getBudgetLimit().min(player.getBalance())
                : player.getBalance();

        int created = 0;
        BigDecimal spent = BigDecimal.ZERO;
        for (Map.Entry<Supplier, List<CreateSupplyRequest.Line>> entry : plan.bySupplier().entrySet()) {
            Supplier supplier = entry.getKey();
            BigDecimal goods = plan.supplierGoodsCost().getOrDefault(supplier.getId(), BigDecimal.ZERO);
            BigDecimal fee = supplier.getDeliveryFee()
                    .multiply(BigDecimal.valueOf(100 - deliveryDiscountPercent))
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            BigDecimal orderTotal = goods.add(fee);

            if (goods.compareTo(supplier.getMinOrderValue()) < 0) {
                notificationService.notify(player, store, NotificationSeverity.WARNING, "AUTOMATION_MIN_ORDER",
                        "Автозакупка «" + store.getName() + "»: сумма " + goods + " ₽ меньше минимальной у «"
                                + supplier.getName() + "» (" + supplier.getMinOrderValue() + " ₽)",
                        player.getGameDay());
                continue;
            }
            if (spent.add(orderTotal).compareTo(budget) > 0) {
                notificationService.notify(player, store, NotificationSeverity.WARNING, "AUTOMATION_BUDGET",
                        "Автозакупка «" + store.getName() + "» остановлена: лимит бюджета исчерпан",
                        player.getGameDay());
                break;
            }
            try {
                // Закупка выполняется в отдельной транзакции: сбой одной поставки
                // не должен откатывать продажи и расходы уже обработанного дня.
                transactionTemplate.executeWithoutResult(status ->
                        supplyService.createSupply(player.getId(), store.getId(),
                                new CreateSupplyRequest(supplier.getId(), entry.getValue(), true), "AUTO"));
                spent = spent.add(orderTotal);
                created++;
            } catch (ApiException ex) {
                notificationService.notify(player, store, NotificationSeverity.WARNING, "AUTOMATION_FAILED",
                        "Автозакупка «" + store.getName() + "»: " + ex.getMessage(), player.getGameDay());
                log.warn("Automation failed for store {}: {}", store.getId(), ex.getMessage());
            }
        }
        return created;
    }

    /**
     * Немедленный запуск автозакупки из интерфейса. Настройки при этом
     * должны быть включены, иначе операция не выполняется.
     */
    public int runNow(Long playerId, Long storeId) {
        Store store = storeRepository.findByIdAndPlayerId(storeId, playerId)
                .orElseThrow(() -> ApiException.notFound("STORE_NOT_FOUND", "Магазин не найден"));
        Player player = playerRepository.findByIdForUpdate(playerId)
                .orElseThrow(() -> ApiException.notFound("PLAYER_NOT_FOUND", "Игрок не найден"));
        AutomationSettings settings = settingsRepository.findByStoreId(storeId)
                .orElseThrow(() -> ApiException.badRequest("AUTOMATION_DISABLED",
                        "Для магазина не настроена автоматизация"));
        if (!settings.isEnabled()) {
            throw ApiException.badRequest("AUTOMATION_DISABLED", "Автоматизация магазина выключена");
        }
        return runForStore(store, player);
    }

    /**
     * Автоматизация для всех магазинов игрока.
     */
    public int runForPlayer(Player player) {
        int total = 0;
        for (Store store : storeRepository.findByPlayerIdAndStatus(player.getId(),
                com.larek.trade.domain.enums.StoreStatus.OPEN)) {
            total += runForStore(store, player);
        }
        return total;
    }

    public record RestockPlan(
            Map<Supplier, List<CreateSupplyRequest.Line>> bySupplier,
            Map<Long, BigDecimal> supplierGoodsCost,
            BigDecimal total
    ) {
        public static RestockPlan empty() {
            return new RestockPlan(Map.of(), Map.of(), Money.zero());
        }
    }
}