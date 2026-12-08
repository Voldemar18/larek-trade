package com.larek.trade.service;

import com.larek.trade.common.Money;
import com.larek.trade.config.GameProperties;
import com.larek.trade.domain.Player;
import com.larek.trade.domain.Store;
import com.larek.trade.domain.enums.NotificationSeverity;
import com.larek.trade.domain.enums.StoreStatus;
import com.larek.trade.domain.enums.TransactionType;
import com.larek.trade.repository.CustomerActivityRepository;
import com.larek.trade.repository.DemandHistoryRepository;
import com.larek.trade.repository.PlayerRepository;
import com.larek.trade.repository.StoreRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * Расчёт одного игрового дня: продажи, аренда, зарплаты, приёмка поставок.
 *
 * Вынесено в отдельный бин, чтобы транзакция дня завершалась до запуска
 * автоматических закупок. Иначе автозакупка блокирует строку игрока,
 * которую держит транзакция дня, и обе транзакции ждут друг друга.
 */
@Service
public class DaySimulationService {

    private static final Logger log = LoggerFactory.getLogger(DaySimulationService.class);

    private final PlayerRepository playerRepository;
    private final StoreRepository storeRepository;
    private final DemandHistoryRepository demandHistoryRepository;
    private final CustomerActivityRepository customerActivityRepository;
    private final SalesService salesService;
    private final FinanceService financeService;
    private final SupplyService supplyService;
    private final NotificationService notificationService;
    private final ProgressService progressService;
    private final GameProperties properties;

    public DaySimulationService(PlayerRepository playerRepository,
                                StoreRepository storeRepository,
                                DemandHistoryRepository demandHistoryRepository,
                                CustomerActivityRepository customerActivityRepository,
                                SalesService salesService,
                                FinanceService financeService,
                                SupplyService supplyService,
                                NotificationService notificationService,
                                ProgressService progressService,
                                GameProperties properties) {
        this.playerRepository = playerRepository;
        this.storeRepository = storeRepository;
        this.demandHistoryRepository = demandHistoryRepository;
        this.customerActivityRepository = customerActivityRepository;
        this.salesService = salesService;
        this.financeService = financeService;
        this.supplyService = supplyService;
        this.notificationService = notificationService;
        this.progressService = progressService;
        this.properties = properties;
    }

    public record DayCore(int gameDay, int storesProcessed, BigDecimal revenue, BigDecimal expenses,
                          BigDecimal profit, int unitsSold, int suppliesDelivered) {
    }

    /**
     * Полный расчёт дня в одной транзакции: продажи, расходы, поставки, смена дня.
     */
    @Transactional
    public DayCore advanceDay(Long playerId) {
        Player player = playerRepository.findById(playerId).orElse(null);
        if (player == null) {
            return new DayCore(0, 0, Money.zero(), Money.zero(), Money.zero(), 0, 0);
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

            BigDecimal rent = Money.of(store.getRent());
            if (rent.signum() > 0) {
                if (financeService.canAfford(player, rent)) {
                    financeService.debit(player, store, TransactionType.RENT_EXPENSE, rent,
                            "STORE", store.getId(), "Аренда магазина «" + store.getName() + "»", day);
                    expenses = expenses.add(rent);
                } else {
                    notificationService.notify(player, store, NotificationSeverity.CRITICAL, "RENT_UNPAID",
                            "Не хватает средств на аренду «" + store.getName() + "» (" + rent + " ₽)", day);
                }
            }

            BigDecimal salary = GameConstants.STAFF_COST_PER_LEVEL
                    .multiply(BigDecimal.valueOf(Math.max(0, store.getLevel() - 1)));
            if (salary.signum() > 0 && financeService.canAfford(player, salary)) {
                financeService.debit(player, store, TransactionType.SALARY_EXPENSE, salary,
                        "STORE", store.getId(), "Зарплата персонала «" + store.getName() + "»", day);
                expenses = expenses.add(salary);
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

        player.setGameDay(day + 1);
        playerRepository.save(player);

        int retention = properties.getSimulation().getHistoryRetentionDays();
        if (day > retention) {
            demandHistoryRepository.deleteByGameDayLessThan(day - retention);
            customerActivityRepository.deleteByGameDayLessThan(day - retention);
        }

        BigDecimal netProfit = Money.of(profit.subtract(expenses));
        log.debug("Day {} for player {}: revenue {} expenses {} units {}",
                day, playerId, revenue, expenses, units);
        return new DayCore(day, storesProcessed, Money.of(revenue), Money.of(expenses), netProfit,
                units, delivered);
    }
}
