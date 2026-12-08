package com.larek.trade.unit;

import com.larek.trade.service.GameConstants;
import com.larek.trade.service.ProgressService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Игровые константы и прогрессия")
class GameConstantsTest {

    @Test
    @DisplayName("Опыт для следующего уровня растёт")
    void experienceThresholdGrows() {
        assertThat(GameConstants.experienceForLevel(2))
                .isGreaterThan(GameConstants.experienceForLevel(1));
        assertThat(GameConstants.experienceForLevel(5))
                .isGreaterThan(GameConstants.experienceForLevel(4));
    }

    @Test
    @DisplayName("Стоимость улучшения растёт с уровнем")
    void upgradeCostGrowsWithLevel() {
        BigDecimal level1 = GameConstants.upgradeCost("WAREHOUSE", 1, BigDecimal.ONE);
        BigDecimal level3 = GameConstants.upgradeCost("WAREHOUSE", 3, BigDecimal.ONE);
        assertThat(level3).isGreaterThan(level1);
    }

    @Test
    @DisplayName("Дорогой район делает улучшения дороже")
    void districtMultiplierAffectsUpgradeCost() {
        BigDecimal cheap = GameConstants.upgradeCost("SHOWROOM", 1, new BigDecimal("0.7"));
        BigDecimal expensive = GameConstants.upgradeCost("SHOWROOM", 1, new BigDecimal("1.8"));
        assertThat(expensive).isGreaterThan(cheap);
    }

    @Test
    @DisplayName("Возможности открываются по уровням")
    void featuresUnlockByLevel() {
        assertThat(ProgressService.unlockCodes(1)).containsExactly("BASIC");
        assertThat(ProgressService.unlockCodes(2)).contains("AUTOMATION");
        assertThat(ProgressService.unlockCodes(3)).contains("TRANSFER");
        assertThat(ProgressService.unlockCodes(4)).contains("MULTI_DISTRICT");
        assertThat(ProgressService.unlockCodes(6)).contains("CHAIN");
        assertThat(ProgressService.unlockCodes(8)).contains("EMPIRE");
    }

    @Test
    @DisplayName("Названия уровней заданы для всех уровней")
    void levelTitlesDefined() {
        for (int level = 1; level <= GameConstants.MAX_LEVEL; level++) {
            assertThat(ProgressService.levelTitle(level)).isNotBlank();
        }
    }
}