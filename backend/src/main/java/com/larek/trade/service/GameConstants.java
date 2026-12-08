package com.larek.trade.service;

import java.math.BigDecimal;

/**
 * Экономические константы игры. Собраны в одном месте, чтобы баланс
 * можно было настраивать и покрывать тестами.
 */
public final class GameConstants {

    private GameConstants() {
    }

    /** Стартовый капитал нового игрока. */
    public static final BigDecimal STARTING_CAPITAL = new BigDecimal("45000.00");

    /** Множитель, переводящий «проходимость» района в единицы товара. */
    public static final double UNIT_FACTOR = 3.0;

    /** Максимум единиц одного товара, продаваемых за день. */
    public static final int MAX_UNITS_PER_PRODUCT_PER_DAY = 60;

    /** Базовый размер корзины (единиц товара на одного покупателя). */
    public static final double AVG_BASKET_UNITS = 2.2;

    /** Базовая цена открытия магазина. */
    public static final BigDecimal BASE_OPENING_COST = new BigDecimal("25000.00");

    /** Рост цены открытия за каждый уже имеющийся магазин. */
    public static final double OPENING_COST_GROWTH = 0.6;

    /** Базовая дневная аренда. */
    public static final BigDecimal BASE_DAILY_RENT = new BigDecimal("380.00");

    /** Прирост аренды за уровень магазина. */
    public static final double RENT_LEVEL_GROWTH = 0.35;

    /** Дневная зарплата персонала за каждый уровень выше первого. */
    public static final BigDecimal STAFF_COST_PER_LEVEL = new BigDecimal("120.00");

    /** Базовая вместимость склада. */
    public static final int BASE_WAREHOUSE_CAPACITY = 300;

    /** Прирост вместимости склада за уровень улучшения. */
    public static final int WAREHOUSE_CAPACITY_PER_LEVEL = 150;

    /** Базовая привлекательность магазина. */
    public static final double BASE_ATTRACTIVENESS = 1.0;

    /** Шаг изменения индекса спроса за день. */
    public static final double DEMAND_ADAPTATION_STEP = 0.06;

    /** Границы индекса спроса. */
    public static final double DEMAND_MIN = 0.35;
    public static final double DEMAND_MAX = 2.20;

    /** Целевая доля продаж относительно потенциала (для адаптации спроса). */
    public static final double DEMAND_TARGET_RATIO = 0.65;

    /** Скорость затухания спроса, если товар не продаётся. */
    public static final double DEMAND_DECAY = 0.04;

    /** Опыт за каждую завершённую продажу. */
    public static final int XP_PER_SALE = 2;

    /** Опыт за открытие магазина. */
    public static final int XP_PER_STORE = 120;

    /** Опыт за улучшение. */
    public static final int XP_PER_UPGRADE = 60;

    /** Опыт, необходимый для перехода на уровень (level -> level+1). */
    public static int experienceForLevel(int level) {
        return 200 + (level - 1) * 260;
    }

    /** Максимальный уровень бизнеса. */
    public static final int MAX_LEVEL = 10;

    /** Стоимость улучшения. */
    public static BigDecimal upgradeCost(String type, int nextLevel, BigDecimal openingCostMultiplier) {
        BigDecimal base = switch (type) {
            case "WAREHOUSE" -> new BigDecimal("9000.00");
            case "SHOWROOM" -> new BigDecimal("14000.00");
            case "ASSORTMENT" -> new BigDecimal("7500.00");
            case "AUTOMATION" -> new BigDecimal("18000.00");
            default -> new BigDecimal("10000.00");
        };
        double factor = Math.pow(1.65, nextLevel - 1);
        return base.multiply(BigDecimal.valueOf(factor))
                .multiply(openingCostMultiplier)
                .setScale(2, java.math.RoundingMode.HALF_UP);
    }
}