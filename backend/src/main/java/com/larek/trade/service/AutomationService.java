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
import com.larek.trade.domain.enums.StoreStatus;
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
 *  2. Целевой остаток = maxStock, но не меньше minStock × orderMultiplier.
 *  3. Количество = целевой остаток − текущий остаток.
 *  4. Сумма закупки не превышает budgetLimit и свободные деньги игрока.
 *  5. Если сумма меньше минимального заказа поставщика — закупка не оформляется,
 *     игрок получает уведомление.
 *
 * Класс намеренно не помечен @Transactional: каждая поставка оформляется
 * в своей транзакции, поэтому сбой одной не откатывает остальные.
 */
@Service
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

    public AutomationService(AutomationSettingsRepository settingsRepository,
                             StoreRepository storeRepository,
                             StoreProductRepository storeProductRepository,
                             WarehouseRepository warehouseRepository,
                             StoreUpgradeRepository upgradeRepository,
                             PlayerRepository playerRepository,
                             WarehouseService warehouseService,
                             SupplierService supplierService,
                             SupplyService supplyService,
                             NotificationService notificationService) {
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
    }

    /**
     * Готовая заявка на одного поставщика: только примитивы, без ленивых сущностей.
     */
    public record RestockOrder(
            Long supplierId,
            String supplierName,
            BigDecimal deliveryFee,
            BigDecimal minOrderValue,
            List<CreateSupplyRequest.Line> lines,
            BigDecimal goodsCost
    ) {
    }

    public record RestockPlan(List<RestockOrder> orders, BigDecimal total) {
        public static RestockPlan empty() {
            return new RestockPlan(List.of(), Money.zero());
        }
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

    @Transactional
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
     * Расчёт потребности в закупке. Возвращает полностью отсоединённый план:
     * только идентификаторы, количества и суммы, без ленивых ссылок на сущности.
     */
    @Transactional(readOnly = true)
    public RestockPlan planRestock(Store store, AutomationSettings settings) {
        var warehouse = warehouseRepository.findByStoreId(store.getId()).orElse(null);
        if (warehouse == null) {
            return RestockPlan.empty();
        }
        Map<Long, StoreProduct> assortment = new LinkedHashMap<>();
        storeProductRepository.findByStoreIdAndActiveTrue(store.getId())
                .forEach(sp -> assortment.put(sp.getProduct().getId(), sp));

        Map<Long, List<CreateSupplyRequest.Line>> linesBySupplier = new LinkedHashMap<>();
        Map<Long, BigDecimal> goodsBySupplier = new LinkedHashMap<>();
        Map<Long, RestockOrder> orders = new LinkedHashMap<>();
        BigDecimal total = BigDecimal.ZERO;

        for (WarehouseItem item : warehouseService.lowStock(store.getId())) {
            Long productId = item.getProduct().getId();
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
            linesBySupplier.computeIfAbsent(supplier.getId(), id -> new ArrayList<>())
                    .add(new CreateSupplyRequest.Line(productId, quantity));
            goodsBySupplier.merge(supplier.getId(), lineTotal, BigDecimal::add);
            // Данные поставщика копируем сразу, пока сессия открыта
            orders.putIfAbsent(supplier.getId(), new RestockOrder(
                    supplier.getId(), supplier.getName(),
                    Money.of(supplier.getDeliveryFee()), Money.of(supplier.getMinOrderValue()),
                    new ArrayList<>(), Money.zero()));
            total = total.add(lineTotal);
        }

        List<RestockOrder> result = new ArrayList<>();
        for (Map.Entry<Long, RestockOrder> entry : orders.entrySet()) {
            Long supplierId = entry.getKey();
            RestockOrder base = entry.getValue();
            BigDecimal goods = Money.of(goodsBySupplier.getOrDefault(supplierId, BigDecimal.ZERO));
            result.add(new RestockOrder(base.supplierId(), base.supplierName(), base.deliveryFee(),
                    base.minOrderValue(), linesBySupplier.get(supplierId), goods));
        }
        return new RestockPlan(result, Money.of(total));
    }

    @Transactional(readOnly = true)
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
        if (plan.orders().isEmpty()) {
            return 0;
        }
        int deliveryDiscountPercent = Math.min(50,
                5 * upgradeRepository.countByStoreIdAndType(store.getId(), UpgradeType.AUTOMATION));

        BigDecimal balance = playerRepository.findById(player.getId())
                .map(Player::getBalance)
                .orElse(BigDecimal.ZERO);
        BigDecimal budget = settings.getBudgetLimit().signum() > 0
                ? settings.getBudgetLimit().min(balance)
                : balance;

        int created = 0;
        BigDecimal spent = BigDecimal.ZERO;
        int gameDay = playerRepository.findById(player.getId()).map(Player::getGameDay).orElse(1);

        for (RestockOrder order : plan.orders()) {
            BigDecimal fee = order.deliveryFee()
                    .multiply(BigDecimal.valueOf(100 - deliveryDiscountPercent))
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            BigDecimal orderTotal = order.goodsCost().add(fee);

            if (order.goodsCost().compareTo(order.minOrderValue()) < 0) {
                notifySafe(player, store, NotificationSeverity.WARNING, "AUTOMATION_MIN_ORDER",
                        "Автозакупка «" + store.getName() + "»: сумма " + order.goodsCost()
                                + " ₽ меньше минимальной у «" + order.supplierName() + "» ("
                                + order.minOrderValue() + " ₽)", gameDay);
                continue;
            }
            if (spent.add(orderTotal).compareTo(budget) > 0) {
                notifySafe(player, store, NotificationSeverity.WARNING, "AUTOMATION_BUDGET",
                        "Автозакупка «" + store.getName() + "» остановлена: лимит бюджета исчерпан", gameDay);
                break;
            }
            try {
                supplyService.createSupply(player.getId(), store.getId(),
                        new CreateSupplyRequest(order.supplierId(), order.lines(), true), "AUTO");
                spent = spent.add(orderTotal);
                created++;
            } catch (ApiException ex) {
                notifySafe(player, store, NotificationSeverity.WARNING, "AUTOMATION_FAILED",
                        "Автозакупка «" + store.getName() + "»: " + ex.getMessage(), gameDay);
                log.warn("Automation failed for store {}: {}", store.getId(), ex.getMessage());
            }
        }
        return created;
    }

    private void notifySafe(Player player, Store store, NotificationSeverity severity,
                            String type, String message, int gameDay) {
        try {
            notificationService.notify(player, store, severity, type, message, gameDay);
        } catch (RuntimeException ex) {
            log.warn("Не удалось записать уведомление {}: {}", type, ex.getMessage());
        }
    }

    /**
     * Немедленный запуск автозакупки из интерфейса.
     */
    public int runNow(Long playerId, Long storeId) {
        Store store = storeRepository.findByIdAndPlayerId(storeId, playerId)
                .orElseThrow(() -> ApiException.notFound("STORE_NOT_FOUND", "Магазин не найден"));
        Player player = playerRepository.findById(playerId)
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
        for (Store store : storeRepository.findByPlayerIdAndStatus(player.getId(), StoreStatus.OPEN)) {
            try {
                total += runForStore(store, player);
            } catch (RuntimeException ex) {
                log.warn("Автозакупка для магазина {} не выполнена: {}", store.getId(), ex.getMessage());
            }
        }
        return total;
    }
}
