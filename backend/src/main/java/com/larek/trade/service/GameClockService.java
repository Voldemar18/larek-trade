package com.larek.trade.service;

import com.larek.trade.config.GameProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Игровые часы: раз в N секунд продвигают игровой день для всех игроков.
 * Частоту можно отключить (game.clock.enabled=false) или изменить через конфигурацию.
 */
@Service
public class GameClockService {

    private static final Logger log = LoggerFactory.getLogger(GameClockService.class);

    private final GameTickService tickService;
    private final GameProperties properties;

    public GameClockService(GameTickService tickService, GameProperties properties) {
        this.tickService = tickService;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${game.clock.tick-seconds:45}000", initialDelay = 15000)
    public void tick() {
        if (!properties.getClock().isEnabled()) {
            return;
        }
        try {
            tickService.advanceAllPlayers();
        } catch (Exception ex) {
            log.error("Ошибка игрового тика", ex);
        }
    }
}