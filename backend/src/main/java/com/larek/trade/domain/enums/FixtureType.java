package com.larek.trade.domain.enums;

/**
 * Тип обстановки магазина. Каждый предмет влияет на экономику:
 * полки расширяют выкладку, холодильник и стеллажи добавляют место на складе,
 * касса, свет и декор повышают привлекательность.
 */
public enum FixtureType {

    SHELF("Стеллаж", "Витрина для товара: расширяет ассортимент и повышает привлекательность",
            1800.0, 1.6, 3, 0.030, 0),
    FRIDGE("Холодильник", "Держит напитки и скоропорт, добавляет место на складе",
            4200.0, 1.7, 0, 0.050, 15),
    COUNTER("Кассовый прилавок", "Ускоряет обслуживание, повышает конверсию покупателей",
            5600.0, 1.8, 1, 0.080, 0),
    LIGHT("Освещение", "Яркий зал заметнее с улицы",
            900.0, 1.4, 0, 0.040, 0),
    DECOR("Декор и вывески", "Украшает торговый зал и привлекает покупателей",
            2600.0, 1.5, 0, 0.060, 0),
    WAREHOUSE_RACK("Складской стеллаж", "Увеличивает вместимость подсобки",
            3400.0, 1.55, 0, 0.010, 40);

    private final String title;
    private final String description;
    private final double basePrice;
    private final double priceGrowth;
    private final int assortmentBonus;
    private final double attractivenessBonus;
    private final int capacityBonus;

    FixtureType(String title, String description, double basePrice, double priceGrowth,
                int assortmentBonus, double attractivenessBonus, int capacityBonus) {
        this.title = title;
        this.description = description;
        this.basePrice = basePrice;
        this.priceGrowth = priceGrowth;
        this.assortmentBonus = assortmentBonus;
        this.attractivenessBonus = attractivenessBonus;
        this.capacityBonus = capacityBonus;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public int getAssortmentBonus() {
        return assortmentBonus;
    }

    public double getAttractivenessBonus() {
        return attractivenessBonus;
    }

    public int getCapacityBonus() {
        return capacityBonus;
    }

    /**
     * Цена растёт с каждым уже купленным предметом этого типа.
     */
    public java.math.BigDecimal priceFor(int alreadyOwned) {
        double price = basePrice * Math.pow(priceGrowth, Math.max(0, alreadyOwned));
        return java.math.BigDecimal.valueOf(price).setScale(2, java.math.RoundingMode.HALF_UP);
    }
}