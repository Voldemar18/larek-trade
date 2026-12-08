package com.larek.trade.service;

import com.larek.trade.common.Money;
import com.larek.trade.config.GameProperties;
import com.larek.trade.domain.AutomationSettings;
import com.larek.trade.domain.Player;
import com.larek.trade.domain.Store;
import com.larek.trade.domain.enums.NotificationSeverity;
import com.larek.trade.domain.enums.StoreStatus;
import com.larek.trade.domain.enums.TransactionType;
import com.larek.trade.repository.AutomationSettingsRepository;
import com.larek.trade.repository.CustomerActivityRepository;
import com.larek.trade.repository.DemandHistoryRepository;
import com.larek.trade.repository.PlayerRepository;
import com.larek.trade.repository.StoreRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * Игровые сутки: продажи по всем открытым магазинам, аренда, зарплаты,
 * автозакупки и приёмка поставок. Один вызов = один игровой день.
 */
@Service
@Transactional
public class GameTickService {

    private static final Logger log = LoggerFactory.getLogger(GameTickService.class);

    private final PlayerRepository playerRepository;
    private final StoreRepository storeRepository;
    private final AutomationSettingsRepository automationRepository;
    private final DemandHistoryRepository demandHistoryRepository;
    private final CustomerActivityRepository customerActivityRepository;
    private final SalesService salesService;
    private final FinanceService financeService;
    private final SupplyService supplyService;
    private final AutomationService automationService;
    private final NotificationService notificationService;
    private final ProgressService progressService;
    private final GameProperties properties;

    public GameTickService(PlayerRepository playerRepository,
                           StoreRepository storeRepository,
                           AutomationSettingsRepository automationRepository,
                           DemandHistoryRepository demandHistoryRepository,
                           CustomerActivityRepository customerActivityRepository,
                           SalesService salesService,
                           FinanceService financeService,
                           SupplyService supplyService,
                           AutomationService automationService,
                           NotificationService notificationService,
                           ProgressService progressService,
                           GameProperties properties) {
        this.playerRepository = playerRepository;
        this.storeRepository = storeRepository;
        this.automationRepository = automationRepository;
        this.demandHistoryRepository = demandHistoryRepository;
        this.customerActivityRepository = customerActivityRepository;
        this.salesService = salesService;
        this.financeService = financeService;
        this.supplyService = supplyService;
        this.automationService = automationService;
        this.notificationService = notificationService;
        this.progressService = progressService;
        this.properties = properties;
    }

    public record DaySummary(int gameDay, int storesProcessed, BigDecimal revenue, BigDecimal expenses,
                             BigDecimal profit, int unitsSold, int suppliesDelivered, int autoOrders) {
    }

    /**
     * Продвижение всех игроков на один день.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public DaySummary advanceAllPlayers() {
        int stores = 0;
        BigDecimal revenue = BigDecimal.ZERO;
        BigDecimal expenses = BigDecimal.ZERO;
        BigDecimal profit = BigDecimal.ZERO;
        int units = 0;
        int delivered = 0;
        int autoOrders = 0;
        for (Player player : playerRepository.findAll()) {
            DaySummary summary = advancePlayer(player.getId());
            stores += summary.storesProcessed();
            revenue = revenue.add(summary.revenue());
            expenses = expenses.add(summary.expenses());
            profit = profit.add(summary.profit());
            units += summary.unitsSold();
            delivered += summary.suppliesDelivered();
            autoOrders += summary.autoOrders();
        }
        if (stores > 0) {
            log.info("День завершён: магазинов {}, выручка {}, расходы {}, прибыль {}, ед. товара {}, поставок {}, автозаказов {}",
                    stores, revenue, expenses, profit, units, delivered, autoOrders);
        }
        return new DaySummary(0, stores, revenue, expenses, profit, units, delivered, autoOrders);
    }

    /**
     * Один игровой день для конкретного игрока.
     */
    public DaySummary advancePlayer(Long playerId) {
        Player player = playerRepository.findById(playerId).orElse(null);
        if (player == null) {
            return new DaySummary(0, 0, Money.zero(), Money.zero(), Money.zero(), 0, 0, 0);
        }
        int day = player.getGameDay();
        List<Store> stores = storeRepository.findByPlayerIdAndStatus(playerId, StoreStatus.OPEN);

        BigDecimal revenue = BigDecimal.ZERO;
        BigDecimal expenses = BigDecimal.ZERO;
        BigDecimal profit = BigDecimal.ZERO;
        int units = 0;
        int storesProcessed = 0;

        for (Store store : stores) {
            SalesService.DayResult result = salesService.simulateDay(store, player, day);
            revenue = revenue.add(result.revenue());
            profit = profit.add(result.profit());
            units += result.unitsSold();
            storesProcessed++;

            // Аренда
            BigDecimal rent = Money.of(store.getRent());
            if (rent.signum() > 0) {
                if (financeService.canAfford(player, rent)) {
                    financeService.debit(player, store, TransactionType.RENT_EXPENSE, rent,
                            "STORE", store.getId(), "Аренда магазина «" + store.getName() + "»", day);
                    expenses = expenses.add(rent);
                } else {
                    notificationService.notify(player, store, NotificationSeverity.CRITICAL, "RENT_UNPAID",
                            "Не хватает средств на аренду «" + store.getName() + "» (" + rent + " ₽)",
                            day);
                }
            }
            // Зарплата персонала
            BigDecimal salary = GameConstants.STAFF_COST_PER_LEVEL
                    .multiply(BigDecimal.valueOf(Math.max(0, store.getLevel() - 1)));
            if (salary.signum() > 0) {
                if (financeService.canAfford(player, salary)) {
                    financeService.debit(player, store, TransactionType.SALARY_EXPENSE, salary,
                            "STORE", store.getId(), "Зарплата персонала «" + store.getName() + "»", day);
                    expenses = expenses.add(salary);
                }
            }
            if (result.unitsSold() > 0) {
                progressService.registerSale(player, result.revenue(), result.profit());
                progressService.addExperience(player, Math.max(1, result.unitsSold() / 5));
            }
            if (result.missedUnits() > 0 && result.unitsSold() == 0) {
                notificationService.notify(player, store, NotificationSeverity.WARNING, "NO_STOCK",
                        "«" + store.getName() + "»: товар закончился, покупатели уходят", day);
            }
        }

        int delivered = supplyService.deliverPending();

        int autoOrders = 0;
        for (Store store : stores) {
            AutomationSettings settings = automationRepository.findByStoreId(store.getId()).orElse(null);
            if (settings != null && settings.isEnabled()) {
                autoOrders += automationService.runForStore(store, player);
            }
        }

        player.setGameDay(day + 1);
        playerRepository.save(player);

        int retention = properties.getSimulation().getHistoryRetentionDays();
        if (day > retention) {
            demandHistoryRepository.deleteByGameDayLessThan(day - retention);
            customerActivityRepository.deleteByGameDayLessThan(day - retention);
        }

        BigDecimal netProfit = Money.of(profit.subtract(expenses));
        return new DaySummary(day, storesProcessed, Money.of(revenue), Money.of(expenses), netProfit,
                units, delivered, autoOrders);
    }
}