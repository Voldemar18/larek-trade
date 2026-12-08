package com.larek.trade.service;

import com.larek.trade.common.Money;
import com.larek.trade.common.PageResponse;
import com.larek.trade.domain.Player;
import com.larek.trade.domain.Product;
import com.larek.trade.domain.Store;
import com.larek.trade.domain.Supplier;
import com.larek.trade.domain.SupplierOffer;
import com.larek.trade.domain.Supply;
import com.larek.trade.domain.SupplyItem;
import com.larek.trade.domain.Warehouse;
import com.larek.trade.domain.enums.NotificationSeverity;
import com.larek.trade.domain.enums.SupplyStatus;
import com.larek.trade.domain.enums.TransactionType;
import com.larek.trade.exception.ApiException;
import com.larek.trade.repository.ProductRepository;
import com.larek.trade.repository.PlayerRepository;
import com.larek.trade.repository.StoreRepository;
import com.larek.trade.repository.SupplyItemRepository;
import com.larek.trade.repository.SupplyRepository;
import com.larek.trade.repository.WarehouseRepository;
import com.larek.trade.web.dto.CreateSupplyRequest;
import com.larek.trade.web.dto.SupplyDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Закупки: оформление поставки, оплата, приёмка на склад, история закупок.
 */
@Service
@Transactional
public class SupplyService {

    private static final Logger log = LoggerFactory.getLogger(SupplyService.class);

    private final SupplyRepository supplyRepository;
    private final SupplyItemRepository supplyItemRepository;
    private final StoreRepository storeRepository;
    private final ProductRepository productRepository;
    private final PlayerRepository playerRepository;
    private final WarehouseRepository warehouseRepository;
    private final SupplierService supplierService;
    private final WarehouseService warehouseService;
    private final FinanceService financeService;
    private final NotificationService notificationService;

    public SupplyService(SupplyRepository supplyRepository,
                         SupplyItemRepository supplyItemRepository,
                         StoreRepository storeRepository,
                         ProductRepository productRepository,
                         PlayerRepository playerRepository,
                         WarehouseRepository warehouseRepository,
                         SupplierService supplierService,
                         WarehouseService warehouseService,
                         FinanceService financeService,
                         NotificationService notificationService) {
        this.supplyRepository = supplyRepository;
        this.supplyItemRepository = supplyItemRepository;
        this.storeRepository = storeRepository;
        this.productRepository = productRepository;
        this.playerRepository = playerRepository;
        this.warehouseRepository = warehouseRepository;
        this.supplierService = supplierService;
        this.warehouseService = warehouseService;
        this.financeService = financeService;
        this.notificationService = notificationService;
    }

    public SupplyDto createSupply(Long playerId, Long storeId, CreateSupplyRequest request, String source) {
        Store store = storeRepository.findByIdAndPlayerId(storeId, playerId)
                .orElseThrow(() -> ApiException.notFound("STORE_NOT_FOUND", "Магазин не найден"));
        Player player = playerRepository.findByIdForUpdate(playerId)
                .orElseThrow(() -> ApiException.notFound("PLAYER_NOT_FOUND", "Игрок не найден"));
        Supplier supplier = supplierService.requireSupplier(request.supplierId());

        List<SupplyItem> items = new ArrayList<>();
        BigDecimal goodsCost = BigDecimal.ZERO;
        int totalUnits = 0;

        for (CreateSupplyRequest.Line line : request.items()) {
            SupplierOffer offer = supplierService.requireOffer(supplier.getId(), line.productId());
            int quantity = line.quantity();
            if (quantity < offer.getMinQuantity()) {
                throw ApiException.badRequest("MIN_QUANTITY",
                        "Минимальная партия для товара «" + offer.getProduct().getName() + "» — "
                                + offer.getMinQuantity());
            }
            BigDecimal lineTotal = Money.multiply(offer.getUnitPrice(), quantity);
            goodsCost = goodsCost.add(lineTotal);
            totalUnits += quantity;

            SupplyItem item = new SupplyItem();
            item.setProduct(offer.getProduct());
            item.setQuantity(quantity);
            item.setUnitCost(Money.cost(offer.getUnitPrice()));
            item.setLineTotal(lineTotal);
            items.add(item);
        }

        goodsCost = Money.of(goodsCost);
        if (goodsCost.compareTo(supplier.getMinOrderValue()) < 0) {
            throw ApiException.badRequest("MIN_ORDER_VALUE",
                    "Минимальная сумма заказа у поставщика — " + supplier.getMinOrderValue() + " ₽");
        }

        Warehouse warehouse = warehouseService.requireWarehouse(storeId);
        long currentUnits = warehouseService.totalUnits(storeId);
        long pendingUnits = pendingUnitsForStore(storeId);
        if (currentUnits + pendingUnits + totalUnits > warehouse.getCapacity()) {
            throw ApiException.conflict("WAREHOUSE_CAPACITY",
                    "Склад не вместит заказ: свободно "
                            + Math.max(0, warehouse.getCapacity() - currentUnits - pendingUnits) + " ед.");
        }

        BigDecimal deliveryFee = Money.of(supplier.getDeliveryFee());
        BigDecimal totalCost = Money.of(goodsCost.add(deliveryFee));

        Supply supply = new Supply();
        supply.setStore(store);
        supply.setSupplier(supplier);
        supply.setPlayer(player);
        supply.setStatus(SupplyStatus.ORDERED);
        supply.setGameDay(player.getGameDay());
        supply.setOrderedAt(Instant.now());
        supply.setGoodsCost(goodsCost);
        supply.setDeliveryFee(deliveryFee);
        supply.setTotalCost(totalCost);
        supply.setSource(source);
        items.forEach(i -> {
            i.setSupply(supply);
            supply.getItems().add(i);
        });

        financeService.debit(player, store, TransactionType.PURCHASE_EXPENSE, goodsCost,
                "SUPPLY", null, "Закупка товара у «" + supplier.getName() + "»", player.getGameDay());
        if (deliveryFee.signum() > 0) {
            financeService.debit(player, store, TransactionType.DELIVERY_FEE, deliveryFee,
                    "SUPPLY", null, "Доставка от «" + supplier.getName() + "»", player.getGameDay());
        }

        Supply saved = supplyRepository.save(supply);
        boolean immediate = Boolean.TRUE.equals(request.deliverImmediately());
        if (immediate) {
            deliver(saved, player, true);
        } else {
            notificationService.notify(player, store, NotificationSeverity.INFO, "SUPPLY_ORDERED",
                    "Заказ у «" + supplier.getName() + "» оформлен на " + totalCost + " ₽",
                    player.getGameDay());
        }
        log.debug("Supply {} created for store {} total {}", saved.getId(), storeId, totalCost);
        return toDto(saved);
    }

    /**
     * Приёмка поставки на склад. Идемпотентна по статусу.
     */
    public void deliver(Supply supply, Player player, boolean immediate) {
        if (supply.getStatus() != SupplyStatus.ORDERED) {
            return;
        }
        Store store = supply.getStore();
        for (SupplyItem item : supply.getItems()) {
            Product product = item.getProduct();
            warehouseService.receive(store.getId(), product, item.getQuantity(), item.getUnitCost());
        }
        supply.setStatus(SupplyStatus.DELIVERED);
        supply.setDeliveredAt(Instant.now());
        supplyRepository.save(supply);

        notificationService.notify(player, store, NotificationSeverity.SUCCESS, "SUPPLY_DELIVERED",
                "Поставка от «" + supply.getSupplier().getName() + "» принята на склад «" + store.getName() + "»",
                player.getGameDay());
    }

    /**
     * Доставка всех заказов, у которых истёк срок поставки. Вызывается игровыми часами.
     */
    public int deliverPending() {
        List<Supply> ordered = supplyRepository.findAll().stream()
                .filter(s -> s.getStatus() == SupplyStatus.ORDERED)
                .toList();
        int delivered = 0;
        Instant now = Instant.now();
        for (Supply supply : ordered) {
            Duration lead = Duration.ofHours(supply.getSupplier().getLeadTimeHours());
            if (supply.getOrderedAt().plus(lead).isBefore(now)) {
                deliver(supply, supply.getPlayer(), false);
                delivered++;
            }
        }
        return delivered;
    }

    @Transactional(readOnly = true)
    public PageResponse<SupplyDto> listForStore(Long playerId, Long storeId, Pageable pageable) {
        storeRepository.findByIdAndPlayerId(storeId, playerId)
                .orElseThrow(() -> ApiException.notFound("STORE_NOT_FOUND", "Магазин не найден"));
        return PageResponse.of(supplyRepository.findByStoreIdOrderByOrderedAtDesc(storeId, pageable), this::toDto);
    }

    @Transactional(readOnly = true)
    public PageResponse<SupplyDto> listForPlayer(Long playerId, Pageable pageable) {
        return PageResponse.of(supplyRepository.findByPlayerIdOrderByOrderedAtDesc(playerId, pageable), this::toDto);
    }

    private long pendingUnitsForStore(Long storeId) {
        return supplyRepository.findByStoreIdAndStatus(storeId, SupplyStatus.ORDERED).stream()
                .flatMap(s -> s.getItems().stream())
                .mapToLong(SupplyItem::getQuantity)
                .sum();
    }

    public SupplyDto toDto(Supply supply) {
        List<SupplyDto.Item> items = supply.getItems().stream()
                .map(i -> new SupplyDto.Item(i.getProduct().getId(), i.getProduct().getName(),
                        i.getQuantity(), Money.cost(i.getUnitCost()), Money.of(i.getLineTotal())))
                .toList();
        return new SupplyDto(supply.getId(), supply.getStore().getId(), supply.getStore().getName(),
                supply.getSupplier().getId(), supply.getSupplier().getName(),
                supply.getStatus().name(), supply.getGameDay(), supply.getOrderedAt(), supply.getDeliveredAt(),
                Money.of(supply.getGoodsCost()), Money.of(supply.getDeliveryFee()), Money.of(supply.getTotalCost()),
                supply.getSource(), items);
    }

    @Transactional(readOnly = true)
    public SupplyDto get(Long playerId, Long supplyId) {
        Supply supply = supplyRepository.findById(supplyId)
                .orElseThrow(() -> ApiException.notFound("SUPPLY_NOT_FOUND", "Поставка не найдена"));
        if (!supply.getPlayer().getId().equals(playerId)) {
            throw ApiException.notFound("SUPPLY_NOT_FOUND", "Поставка не найдена");
        }
        return toDto(supply);
    }
}