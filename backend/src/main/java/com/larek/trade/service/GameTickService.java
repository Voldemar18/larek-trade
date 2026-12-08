package com.larek.trade.service;

import com.larek.trade.common.Money;
import com.larek.trade.config.GameProperties;
import com.larek.trade.domain.AutomationSettings;
import com.larek.trade.domain.Player;
import com.larek.trade.domain.Store;
import com.larek.trade.domain.enums.StoreStatus;
import com.larek.trade.repository.AutomationSettingsRepository;
import com.larek.trade.repository.PlayerRepository;
import com.larek.trade.repository.StoreRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

/**
 * Игровые сутки: расчёт дня, затем автоматические закупки.
 *
 * Методы намеренно не объединены одной транзакцией: расчёт дня коммитится
 * первым, и только после этого запускается автоматизация. Так каждая
 * автозакупка работает в своей транзакции и не блокирует строку игрока,
 * которую держит расчёт дня.
 */
@Service
public class GameTickService {

    private static final Logger log = LoggerFactory.getLogger(GameTickService.class);

    private final PlayerRepository playerRepository;
    private final StoreRepository storeRepository;
    private final AutomationSettingsRepository automationRepository;
    private final DaySimulationService daySimulationService;
    private final AutomationService automationService;
    private final GameProperties properties;

    public GameTickService(PlayerRepository playerRepository,
                           StoreRepository storeRepository,
                           AutomationSettingsRepository automationRepository,
                           DaySimulationService daySimulationService,
                           AutomationService automationService,
                           GameProperties properties) {
        this.playerRepository = playerRepository;
        this.storeRepository = storeRepository;
        this.automationRepository = automationRepository;
        this.daySimulationService = daySimulationService;
        this.automationService = automationService;
        this.properties = properties;
    }

    public record DaySummary(int gameDay, int storesProcessed, BigDecimal revenue, BigDecimal expenses,
                             BigDecimal profit, int unitsSold, int suppliesDelivered, int autoOrders) {
    }

    /**
     * Продвижение всех игроков на один день.
     */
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
            log.info("День завершён: магазинов {}, выручка {}, расходы {}, прибыль {}, ед. товара {}, "
                            + "поставок {}, автозаказов {}",
                    stores, revenue, expenses, profit, units, delivered, autoOrders);
        }
        return new DaySummary(0, stores, revenue, expenses, profit, units, delivered, autoOrders);
    }

    /**
     * Один игровой день для конкретного игрока: расчёт дня, затем автозакупки.
     */
    public DaySummary advancePlayer(Long playerId) {
        DaySimulationService.DayCore core = daySimulationService.advanceDay(playerId);
        if (core.gameDay() == 0) {
            return new DaySummary(0, 0, Money.zero(), Money.zero(), Money.zero(), 0, 0, 0);
        }

        int autoOrders = 0;
        Player player = playerRepository.findById(playerId).orElse(null);
        if (player != null) {
            List<Store> stores = storeRepository.findByPlayerIdAndStatus(playerId, StoreStatus.OPEN);
            for (Store store : stores) {
                AutomationSettings settings = automationRepository.findByStoreId(store.getId()).orElse(null);
                if (settings == null || !settings.isEnabled()) {
                    continue;
                }
                try {
                    autoOrders += automationService.runForStore(store, player);
                } catch (RuntimeException ex) {
                    log.warn("Автозакупка для магазина {} не выполнена: {}", store.getId(), ex.getMessage());
                }
            }
        }

        return new DaySummary(core.gameDay(), core.storesProcessed(), core.revenue(), core.expenses(),
                core.profit(), core.unitsSold(), core.suppliesDelivered(), autoOrders);
    }
}
