package com.larek.trade.service;

import com.larek.trade.common.Money;
import com.larek.trade.domain.CustomerActivity;
import com.larek.trade.domain.DemandHistory;
import com.larek.trade.domain.District;
import com.larek.trade.domain.Player;
import com.larek.trade.domain.Product;
import com.larek.trade.domain.Sale;
import com.larek.trade.domain.SaleItem;
import com.larek.trade.domain.Store;
import com.larek.trade.domain.StoreProduct;
import com.larek.trade.domain.Warehouse;
import com.larek.trade.domain.WarehouseItem;
import com.larek.trade.domain.enums.TransactionType;
import com.larek.trade.repository.CustomerActivityRepository;
import com.larek.trade.repository.DemandHistoryRepository;
import com.larek.trade.repository.SaleItemRepository;
import com.larek.trade.repository.SaleRepository;
import com.larek.trade.repository.StoreProductRepository;
import com.larek.trade.repository.WarehouseItemRepository;
import com.larek.trade.repository.WarehouseRepository;
import com.larek.trade.web.dto.SalesSummaryDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Моделирование продаж. За один игровой день магазин формирует одну «смену»:
 * агрегированный чек со списком проданных позиций, покупателями и себестоимостью.
 *
 * Это осознанное решение: поштучные продажи каждого NPC создавали бы тысячи
 * записей в БД за день и не давали бы выигрыша в геймплее.
 */
@Service
@Transactional
public class SalesService {

    private static final Logger log = LoggerFactory.getLogger(SalesService.class);

    private final SaleRepository saleRepository;
    private final SaleItemRepository saleItemRepository;
    private final StoreProductRepository storeProductRepository;
    private final WarehouseRepository warehouseRepository;
    private final WarehouseItemRepository warehouseItemRepository;
    private final DemandHistoryRepository demandHistoryRepository;
    private final CustomerActivityRepository customerActivityRepository;
    private final DemandService demandService;
    private final FinanceService financeService;

    public SalesService(SaleRepository saleRepository,
                        SaleItemRepository saleItemRepository,
                        StoreProductRepository storeProductRepository,
                        WarehouseRepository warehouseRepository,
                        WarehouseItemRepository warehouseItemRepository,
                        DemandHistoryRepository demandHistoryRepository,
                        CustomerActivityRepository customerActivityRepository,
                        DemandService demandService,
                        FinanceService financeService) {
        this.saleRepository = saleRepository;
        this.saleItemRepository = saleItemRepository;
        this.storeProductRepository = storeProductRepository;
        this.warehouseRepository = warehouseRepository;
        this.warehouseItemRepository = warehouseItemRepository;
        this.demandHistoryRepository = demandHistoryRepository;
        this.customerActivityRepository = customerActivityRepository;
        this.demandService = demandService;
        this.financeService = financeService;
    }

    public record DayResult(BigDecimal revenue, BigDecimal cost, BigDecimal profit, int unitsSold,
                            int customers, int missedUnits, int positions, int visitors) {
        public static DayResult empty() {
            return new DayResult(Money.zero(), Money.zero(), Money.zero(), 0, 0, 0, 0, 0);
        }
    }

    /**
     * Симуляция одного торгового дня для магазина.
     */
    public DayResult simulateDay(Store store, Player player, int gameDay) {
        Warehouse warehouse = warehouseRepository.findByStoreId(store.getId()).orElse(null);
        if (warehouse == null) {
            return DayResult.empty();
        }
        List<StoreProduct> assortment = storeProductRepository.findActiveWithProduct(store.getId());
        if (assortment.isEmpty()) {
            recordActivity(store, gameDay, 0, 0);
            return DayResult.empty();
        }

        Map<Long, WarehouseItem> stock = new HashMap<>();
        for (WarehouseItem item : warehouseItemRepository.findByWarehouseIdOrderByProductNameAsc(warehouse.getId())) {
            stock.put(item.getProduct().getId(), item);
        }

        District district = store.getDistrict();
        double dayFactor = demandService.dayFactor(gameDay);
        double storeFactor = store.getAttractiveness().doubleValue()
                * (1.0 + 0.15 * (store.getLevel() - 1));

        BigDecimal revenue = BigDecimal.ZERO;
        BigDecimal cost = BigDecimal.ZERO;
        int totalUnits = 0;
        int totalMissed = 0;
        int positions = 0;
        double potentialTotal = 0;

        Sale sale = new Sale();
        sale.setStore(store);
        sale.setPlayer(player);
        sale.setGameDay(gameDay);
        sale.setOccurredAt(Instant.now());
        sale.setSource("AUTO");

        List<DemandHistory> histories = new ArrayList<>();

        for (StoreProduct sp : assortment) {
            Product product = sp.getProduct();
            WarehouseItem item = stock.get(product.getId());
            int available = item == null ? 0 : item.getQuantity();

            double priceFactor = demandService.priceFactor(product, sp.getSellingPrice());
            double weight = demandService.demandWeight(sp, district, priceFactor) * storeFactor;
            double jitter = demandService.jitter(gameDay, product.getId());
            double potential = demandService.potentialUnits(district, weight, dayFactor, jitter);
            potentialTotal += potential;

            int expected = (int) Math.min(GameConstants.MAX_UNITS_PER_PRODUCT_PER_DAY, Math.round(potential));
            int sold = Math.min(expected, available);
            int missed = Math.max(0, expected - sold);

            if (sold > 0 && item != null) {
                BigDecimal unitPrice = Money.of(sp.getSellingPrice());
                BigDecimal unitCost = Money.cost(item.getAvgCost());
                BigDecimal lineTotal = Money.multiply(unitPrice, sold);
                BigDecimal lineCost = Money.multiplyCost(unitCost, sold);

                SaleItem saleItem = new SaleItem();
                saleItem.setSale(sale);
                saleItem.setProduct(product);
                saleItem.setQuantity(sold);
                saleItem.setUnitPrice(unitPrice);
                saleItem.setUnitCost(unitCost);
                saleItem.setLineTotal(lineTotal);
                saleItem.setLineCost(lineCost);
                sale.getItems().add(saleItem);

                revenue = revenue.add(lineTotal);
                cost = cost.add(lineCost);
                totalUnits += sold;
                positions++;

                item.setQuantity(item.getQuantity() - sold);
                warehouseItemRepository.save(item);
            }
            totalMissed += missed;

            BigDecimal adapted = demandService.adaptDemand(sp.getDemandMultiplier(), sold, expected);
            sp.setDemandMultiplier(adapted);
            if (sold > 0) {
                sp.setTotalSold(sp.getTotalSold() + sold);
                sp.setLastSoldDay(gameDay);
            }
            storeProductRepository.save(sp);

            DemandHistory history = new DemandHistory();
            history.setStore(store);
            history.setProduct(product);
            history.setDistrict(district);
            history.setGameDay(gameDay);
            history.setUnitsSold(sold);
            history.setUnitsMissed(missed);
            history.setRevenue(sold > 0 ? Money.multiply(Money.of(sp.getSellingPrice()), sold) : Money.zero());
            history.setAvgPrice(Money.of(sp.getSellingPrice()));
            history.setDemandIndex(adapted);
            histories.add(history);
        }

        if (!histories.isEmpty()) {
            demandHistoryRepository.saveAll(histories);
        }

        int visitors = (int) Math.round(potentialTotal / GameConstants.AVG_BASKET_UNITS);

        if (totalUnits <= 0) {
            recordActivity(store, gameDay, visitors, 0);
            log.debug("Store {} day {}: продаж нет (нет товара или спроса)", store.getId(), gameDay);
            return new DayResult(Money.zero(), Money.zero(), Money.zero(), 0, 0, totalMissed, 0, visitors);
        }

        revenue = Money.of(revenue);
        cost = Money.cost(cost);
        BigDecimal profit = Money.of(revenue.subtract(cost));

        int customers = Math.max(1, (int) Math.round(totalUnits / GameConstants.AVG_BASKET_UNITS));
        sale.setGrossAmount(revenue);
        sale.setCostAmount(cost);
        sale.setProfit(profit);
        sale.setItemsCount(positions);
        sale.setCustomers(customers);
        Sale saved = saleRepository.save(sale);

        financeService.credit(player, store, TransactionType.SALE_REVENUE, revenue,
                "SALE", saved.getId(), "Выручка магазина «" + store.getName() + "»", gameDay);

        recordActivity(store, gameDay, visitors, customers);

        return new DayResult(revenue, cost, profit, totalUnits, customers, totalMissed, positions, visitors);
    }

    private void recordActivity(Store store, int gameDay, int visitors, int buyers) {
        CustomerActivity activity = customerActivityRepository
                .findByStoreIdAndGameDay(store.getId(), gameDay)
                .orElseGet(() -> {
                    CustomerActivity a = new CustomerActivity();
                    a.setStore(store);
                    a.setDistrict(store.getDistrict());
                    a.setGameDay(gameDay);
                    return a;
                });
        activity.setVisitors(visitors);
        activity.setBuyers(buyers);
        activity.setConversion(visitors <= 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf((double) buyers / visitors).setScale(4, RoundingMode.HALF_UP));
        customerActivityRepository.save(activity);
    }

    @Transactional(readOnly = true)
    public SalesSummaryDto summary(Long storeId, int fromDay, int toDay) {
        List<SaleRepository.DailySalesView> rows = saleRepository.aggregateByDay(storeId, fromDay, toDay);
        List<SalesSummaryDto.DailyPointDto> daily = rows.stream()
                .map(r -> new SalesSummaryDto.DailyPointDto(r.getDay(),
                        Money.of(r.getRevenue()), Money.of(r.getCost()), Money.of(r.getProfit()),
                        r.getCustomers() == null ? 0L : r.getCustomers()))
                .toList();
        BigDecimal revenue = daily.stream().map(SalesSummaryDto.DailyPointDto::revenue)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal cost = daily.stream().map(SalesSummaryDto.DailyPointDto::cost)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal profit = daily.stream().map(SalesSummaryDto.DailyPointDto::profit)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<SalesSummaryDto.TopProductDto> top = saleItemRepository.topProducts(storeId, fromDay).stream()
                .map(v -> new SalesSummaryDto.TopProductDto(v.getProductName(),
                        v.getQuantity() == null ? 0L : v.getQuantity(), Money.of(v.getRevenue())))
                .toList();

        return new SalesSummaryDto(Money.of(revenue), Money.of(cost), Money.of(profit),
                daily.size(), daily, top);
    }

    @Transactional(readOnly = true)
    public BigDecimal revenueForDay(Long storeId, int day) {
        return Money.of(saleRepository.revenueForStoreOnDay(storeId, day));
    }
}