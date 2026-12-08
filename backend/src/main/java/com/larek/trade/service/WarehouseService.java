package com.larek.trade.service;

import com.larek.trade.common.Money;
import com.larek.trade.domain.Product;
import com.larek.trade.domain.Store;
import com.larek.trade.domain.StoreProduct;
import com.larek.trade.domain.Warehouse;
import com.larek.trade.domain.WarehouseItem;
import com.larek.trade.exception.ApiException;
import com.larek.trade.exception.InsufficientStockException;
import com.larek.trade.repository.ProductRepository;
import com.larek.trade.repository.StoreProductRepository;
import com.larek.trade.repository.StoreRepository;
import com.larek.trade.repository.WarehouseItemRepository;
import com.larek.trade.repository.WarehouseRepository;
import com.larek.trade.web.dto.WarehouseItemDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Складские операции: остатки, настройки минимального запаса,
 * приёмка и списание по средневзвешенной себестоимости, перемещение между магазинами.
 */
@Service
@Transactional
public class WarehouseService {

    private final WarehouseRepository warehouseRepository;
    private final WarehouseItemRepository itemRepository;
    private final StoreRepository storeRepository;
    private final StoreProductRepository storeProductRepository;
    private final ProductRepository productRepository;

    public WarehouseService(WarehouseRepository warehouseRepository,
                            WarehouseItemRepository itemRepository,
                            StoreRepository storeRepository,
                            StoreProductRepository storeProductRepository,
                            ProductRepository productRepository) {
        this.warehouseRepository = warehouseRepository;
        this.itemRepository = itemRepository;
        this.storeRepository = storeRepository;
        this.storeProductRepository = storeProductRepository;
        this.productRepository = productRepository;
    }

    public Warehouse requireWarehouse(Long storeId) {
        return warehouseRepository.findByStoreId(storeId)
                .orElseThrow(() -> ApiException.notFound("WAREHOUSE_NOT_FOUND", "Склад магазина не найден"));
    }

    public Warehouse createWarehouse(Store store, int capacity) {
        Warehouse warehouse = new Warehouse();
        warehouse.setStore(store);
        warehouse.setCapacity(capacity);
        warehouse.setCreatedAt(Instant.now());
        return warehouseRepository.save(warehouse);
    }

    @Transactional(readOnly = true)
    public List<WarehouseItemDto> items(Long storeId) {
        Warehouse warehouse = requireWarehouse(storeId);
        Map<Long, StoreProduct> assortment = new HashMap<>();
        storeProductRepository.findByStoreIdOrderByProductNameAsc(storeId)
                .forEach(sp -> assortment.put(sp.getProduct().getId(), sp));

        return itemRepository.findByWarehouseIdOrderByProductNameAsc(warehouse.getId()).stream()
                .map(item -> {
                    StoreProduct sp = assortment.get(item.getProduct().getId());
                    BigDecimal sellingPrice = sp != null ? sp.getSellingPrice() : item.getProduct().getRetailPrice();
                    boolean active = sp != null && sp.isActive();
                    BigDecimal stockValue = Money.of(item.getAvgCost().multiply(BigDecimal.valueOf(item.getQuantity())));
                    return new WarehouseItemDto(item.getId(), item.getProduct().getId(), item.getProduct().getSku(),
                            item.getProduct().getName(), item.getProduct().getCategory().getCode(),
                            item.getProduct().getUnit(), item.getQuantity(), item.getMinStock(), item.getMaxStock(),
                            Money.cost(item.getAvgCost()), sellingPrice, active,
                            sp != null ? sp.getDemandMultiplier() : BigDecimal.ONE,
                            stockValue, item.getQuantity() <= item.getMinStock());
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public long totalUnits(Long storeId) {
        Warehouse warehouse = requireWarehouse(storeId);
        return itemRepository.sumQuantity(warehouse.getId());
    }

    @Transactional(readOnly = true)
    public BigDecimal stockValue(Long storeId) {
        Warehouse warehouse = requireWarehouse(storeId);
        return itemRepository.findByWarehouseIdOrderByProductNameAsc(warehouse.getId()).stream()
                .map(i -> i.getAvgCost().multiply(BigDecimal.valueOf(i.getQuantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
    }

    @Transactional(readOnly = true)
    public List<WarehouseItem> lowStock(Long storeId) {
        Warehouse warehouse = requireWarehouse(storeId);
        return itemRepository.findLowStock(warehouse.getId());
    }

    /**
     * Приёмка товара. Себестоимость пересчитывается по средневзвешенному принципу.
     */
    public WarehouseItem receive(Long storeId, Product product, int quantity, BigDecimal unitCost) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Количество приёмки должно быть положительным");
        }
        Warehouse warehouse = requireWarehouse(storeId);
        long currentTotal = itemRepository.sumQuantity(warehouse.getId());
        if (currentTotal + quantity > warehouse.getCapacity()) {
            throw ApiException.conflict("WAREHOUSE_FULL",
                    "Склад переполнен: свободно " + (warehouse.getCapacity() - currentTotal) + " ед., нужно " + quantity);
        }
        WarehouseItem item = itemRepository.findForUpdate(warehouse.getId(), product.getId())
                .orElseGet(() -> newItem(warehouse, product));

        BigDecimal oldCost = item.getAvgCost();
        int oldQty = item.getQuantity();
        int newQty = oldQty + quantity;
        BigDecimal newAvg = oldQty <= 0
                ? Money.cost(unitCost)
                : oldCost.multiply(BigDecimal.valueOf(oldQty))
                        .add(unitCost.multiply(BigDecimal.valueOf(quantity)))
                        .divide(BigDecimal.valueOf(newQty), 4, RoundingMode.HALF_UP);
        item.setAvgCost(Money.cost(newAvg));
        item.setQuantity(newQty);
        item.setLastRestockAt(Instant.now());
        if (item.getMaxStock() < newQty) {
            item.setMaxStock(newQty);
        }
        return itemRepository.save(item);
    }

    /**
     * Списание проданного товара. Возвращает себестоимость списанной партии.
     */
    public BigDecimal deduct(Long storeId, Long productId, int quantity, String productName) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Количество списания должно быть положительным");
        }
        Warehouse warehouse = requireWarehouse(storeId);
        WarehouseItem item = itemRepository.findForUpdate(warehouse.getId(), productId)
                .orElseThrow(() -> new InsufficientStockException(productName, quantity, 0));
        if (item.getQuantity() < quantity) {
            throw new InsufficientStockException(productName, quantity, item.getQuantity());
        }
        BigDecimal cost = item.getAvgCost().multiply(BigDecimal.valueOf(quantity))
                .setScale(4, RoundingMode.HALF_UP);
        item.setQuantity(item.getQuantity() - quantity);
        itemRepository.save(item);
        return cost;
    }

    public WarehouseItemDto updateStockSettings(Long storeId, Long productId, int minStock, int maxStock) {
        if (maxStock <= minStock) {
            throw ApiException.badRequest("INVALID_STOCK_LIMITS",
                    "Максимальный запас должен быть больше минимального");
        }
        Warehouse warehouse = requireWarehouse(storeId);
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> ApiException.notFound("PRODUCT_NOT_FOUND", "Товар не найден"));
        WarehouseItem item = itemRepository.findForUpdate(warehouse.getId(), productId)
                .orElseGet(() -> newItem(warehouse, product));
        item.setMinStock(minStock);
        item.setMaxStock(maxStock);
        itemRepository.save(item);
        return items(storeId).stream()
                .filter(dto -> dto.productId().equals(productId))
                .findFirst()
                .orElseThrow();
    }

    /**
     * Перемещение товара между магазинами одного игрока.
     */
    public void transfer(Long playerId, Long fromStoreId, Long toStoreId, Long productId, int quantity) {
        if (quantity <= 0) {
            throw ApiException.badRequest("INVALID_QUANTITY", "Количество должно быть положительным");
        }
        if (fromStoreId.equals(toStoreId)) {
            throw ApiException.badRequest("SAME_STORE", "Нельзя перемещать товар в тот же магазин");
        }
        Store from = storeRepository.findByIdAndPlayerId(fromStoreId, playerId)
                .orElseThrow(() -> ApiException.notFound("STORE_NOT_FOUND", "Магазин-источник не найден"));
        Store to = storeRepository.findByIdAndPlayerId(toStoreId, playerId)
                .orElseThrow(() -> ApiException.notFound("STORE_NOT_FOUND", "Магазин назначения не найден"));
        Warehouse fromWarehouse = requireWarehouse(from.getId());
        Warehouse toWarehouse = requireWarehouse(to.getId());

        // Блокировки берутся в порядке возрастания id складов, чтобы избежать взаимных блокировок.
        boolean forward = fromWarehouse.getId() < toWarehouse.getId();
        Long firstWarehouse = forward ? fromWarehouse.getId() : toWarehouse.getId();
        Long secondWarehouse = forward ? toWarehouse.getId() : fromWarehouse.getId();
        Optional<WarehouseItem> first = itemRepository.findForUpdate(firstWarehouse, productId);
        Optional<WarehouseItem> second = itemRepository.findForUpdate(secondWarehouse, productId);

        WarehouseItem source = forward ? first.orElse(null) : second.orElse(null);
        WarehouseItem target = forward ? second.orElse(null) : first.orElse(null);

        Product product = productRepository.findById(productId)
                .orElseThrow(() -> ApiException.notFound("PRODUCT_NOT_FOUND", "Товар не найден"));
        if (source == null || source.getQuantity() < quantity) {
            throw new InsufficientStockException(product.getName(), quantity,
                    source == null ? 0 : source.getQuantity());
        }
        long targetTotal = itemRepository.sumQuantity(toWarehouse.getId());
        if (targetTotal + quantity > toWarehouse.getCapacity()) {
            throw ApiException.conflict("WAREHOUSE_FULL",
                    "На складе назначения недостаточно места: свободно "
                            + (toWarehouse.getCapacity() - targetTotal) + " ед.");
        }
        if (target == null) {
            target = newItem(toWarehouse, product);
        }
        BigDecimal movingCost = source.getAvgCost();
        int targetQty = target.getQuantity();
        int newQty = targetQty + quantity;
        BigDecimal newAvg = targetQty <= 0
                ? movingCost
                : target.getAvgCost().multiply(BigDecimal.valueOf(targetQty))
                        .add(movingCost.multiply(BigDecimal.valueOf(quantity)))
                        .divide(BigDecimal.valueOf(newQty), 4, RoundingMode.HALF_UP);

        source.setQuantity(source.getQuantity() - quantity);
        target.setQuantity(newQty);
        target.setAvgCost(Money.cost(newAvg));
        target.setLastRestockAt(Instant.now());
        itemRepository.save(source);
        itemRepository.save(target);
    }

    private WarehouseItem newItem(Warehouse warehouse, Product product) {
        WarehouseItem item = new WarehouseItem();
        item.setWarehouse(warehouse);
        item.setProduct(product);
        item.setQuantity(0);
        item.setMinStock(0);
        item.setMaxStock(60);
        item.setAvgCost(BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP));
        return item;
    }

    /**
     * Создаёт позицию склада, если её ещё нет (используется при добавлении товара в ассортимент).
     */
    public WarehouseItem ensureItem(Long storeId, Product product) {
        Warehouse warehouse = requireWarehouse(storeId);
        return itemRepository.findForUpdate(warehouse.getId(), product.getId())
                .orElseGet(() -> itemRepository.save(newItem(warehouse, product)));
    }

    @Transactional(readOnly = true)
    public List<WarehouseItem> lowStockForStores(List<Long> storeIds) {
        if (storeIds.isEmpty()) {
            return List.of();
        }
        List<Long> warehouseIds = new ArrayList<>();
        for (Long storeId : storeIds) {
            warehouseRepository.findByStoreId(storeId).ifPresent(w -> warehouseIds.add(w.getId()));
        }
        if (warehouseIds.isEmpty()) {
            return List.of();
        }
        return itemRepository.findLowStockForWarehouses(warehouseIds).stream()
                .sorted(Comparator.comparing(i -> i.getProduct().getName()))
                .toList();
    }
}