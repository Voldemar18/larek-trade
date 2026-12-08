package com.larek.trade.web;

import com.larek.trade.config.GameProperties;
import com.larek.trade.service.AutomationService;
import com.larek.trade.service.GameTickService;
import com.larek.trade.service.PlayerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Служебные операции: ручное продвижение игрового дня.
 * Нужны для тестирования и для игроков, которые хотят ускорить симуляцию.
 */
@RestController
@RequestMapping("/api")
@Tag(name = "Симуляция", description = "Ручное управление игровым временем")
public class AdminController {

    private final GameTickService tickService;
    private final PlayerService playerService;
    private final AutomationService automationService;
    private final GameProperties properties;

    public AdminController(GameTickService tickService, PlayerService playerService,
                           AutomationService automationService, GameProperties properties) {
        this.tickService = tickService;
        this.playerService = playerService;
        this.automationService = automationService;
        this.properties = properties;
    }

    @PostMapping("/players/{playerId}/tick")
    @Operation(summary = "Продвинуть игровой день на один шаг")
    public Map<String, Object> tick(@PathVariable Long playerId) {
        GameTickService.DaySummary summary = tickService.advancePlayer(playerId);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("gameDay", playerService.requirePlayer(playerId).getGameDay());
        response.put("storesProcessed", summary.storesProcessed());
        response.put("revenue", summary.revenue());
        response.put("expenses", summary.expenses());
        response.put("profit", summary.profit());
        response.put("unitsSold", summary.unitsSold());
        response.put("suppliesDelivered", summary.suppliesDelivered());
        response.put("autoOrders", summary.autoOrders());
        return response;
    }

    @PostMapping("/players/{playerId}/tick/{days}")
    @Operation(summary = "Продвинуть игровое время на несколько дней")
    public Map<String, Object> tickMany(@PathVariable Long playerId, @PathVariable int days) {
        int limit = Math.min(Math.max(days, 1), 30);
        var totals = new LinkedHashMap<String, Object>();
        int units = 0;
        int delivered = 0;
        int orders = 0;
        for (int i = 0; i < limit; i++) {
            GameTickService.DaySummary summary = tickService.advancePlayer(playerId);
            units += summary.unitsSold();
            delivered += summary.suppliesDelivered();
            orders += summary.autoOrders();
        }
        totals.put("days", limit);
        totals.put("gameDay", playerService.requirePlayer(playerId).getGameDay());
        totals.put("unitsSold", units);
        totals.put("suppliesDelivered", delivered);
        totals.put("autoOrders", orders);
        return totals;
    }

    @PostMapping("/players/{playerId}/automation/run")
    @Operation(summary = "Выполнить автоматические закупки по всем магазинам")
    public Map<String, Object> runAutomation(@PathVariable Long playerId) {
        int orders = automationService.runForPlayer(playerService.requirePlayer(playerId));
        return Map.of("orders", orders);
    }

    @org.springframework.web.bind.annotation.GetMapping("/config")
    @Operation(summary = "Публичная конфигурация игры")
    public Map<String, Object> config() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("clockEnabled", properties.getClock().isEnabled());
        map.put("tickSeconds", properties.getClock().getTickSeconds());
        map.put("citySize", properties.getCity().getSize());
        map.put("maxLevel", com.larek.trade.service.GameConstants.MAX_LEVEL);
        return map;
    }
}