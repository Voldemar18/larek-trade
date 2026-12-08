package com.larek.trade.config;

import com.larek.trade.service.CityService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Подготовка мира при старте приложения: город генерируется один раз,
 * чтобы первый запрос игрока не тратил время на создание зданий.
 */
@Component
public class WorldInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(WorldInitializer.class);

    private final CityService cityService;

    public WorldInitializer(CityService cityService) {
        this.cityService = cityService;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            cityService.ensureCityGenerated();
            log.info("Мир готов к игре");
        } catch (Exception ex) {
            log.error("Не удалось подготовить город при старте", ex);
        }
    }
}
