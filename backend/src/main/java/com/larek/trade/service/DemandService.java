package com.larek.trade.service;

import com.larek.trade.domain.District;
import com.larek.trade.domain.Product;
import com.larek.trade.domain.StoreProduct;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Математика спроса. Все формулы вынесены в чистые функции, чтобы их можно было
 * объяснить и покрыть модульными тестами.
 */
@Service
public class DemandService {

    /**
     * Влияние цены на спрос: (эталонная цена / фактическая цена) ^ эластичность.
     * Дешёвый товар покупают охотнее, дорогой - реже.
     */
    public double priceFactor(Product product, BigDecimal sellingPrice) {
        double reference = product.referencePrice();
        double actual = sellingPrice == null ? reference : sellingPrice.doubleValue();
        if (actual <= 0.01) {
            return 3.0;
        }
        double ratio = reference / actual;
        double elasticity = product.getPriceElasticity().doubleValue();
        double factor = Math.pow(ratio, elasticity);
        return clamp(factor, 0.15, 3.0);
    }

    /**
     * Итоговый вес спроса на товар в конкретном магазине конкретного района.
     */
    public double demandWeight(StoreProduct storeProduct, District district, double priceFactor) {
        Product product = storeProduct.getProduct();
        double base = product.getBaseDemand().doubleValue();
        double category = product.getCategory().getBaseDemand().doubleValue();
        double preference = district.preferenceWeight(product.getCategory().getCode());
        double adaptive = storeProduct.getDemandMultiplier().doubleValue();
        return base * category * preference * adaptive * priceFactor;
    }

    /**
     * Потенциал продаж за день в единицах товара.
     */
    public double potentialUnits(District district, double weight, double dayFactor, double jitter) {
        double traffic = district.getFootTraffic().doubleValue();
        return (traffic / 100.0) * GameConstants.UNIT_FACTOR * weight * dayFactor * jitter;
    }

    /**
     * Детерминированный «шум» продаж: одинаковый для одного дня и товара,
     * но разный между товарами и днями. Даёт предсказуемое поведение в тестах.
     */
    public double jitter(int gameDay, Long productId) {
        long h = gameDay * 0x9E3779B97F4A7C15L + (productId == null ? 17L : productId) * 0xC2B2AE3D27D4EB4FL;
        h ^= (h >>> 30);
        h *= 0xBF58476D1CE4E5B9L;
        h ^= (h >>> 27);
        h *= 0x94D049BB133111EBL;
        h ^= (h >>> 31);
        double u = (h >>> 11) * 0x1.0p-53;
        return 0.85 + 0.30 * u;
    }

    /**
     * Коэффициент дня недели: выходные дают больше покупателей.
     */
    public double dayFactor(int gameDay) {
        int dow = Math.floorMod(gameDay, 7);
        return (dow == 0 || dow == 6) ? 1.25 : 1.0;
    }

    /**
     * Адаптация спроса по истории продаж.
     * Если товар раскупают лучше целевой доли потенциала - спрос растёт,
     * если хуже - падает. Непроданный товар постепенно теряет популярность.
     */
    public BigDecimal adaptDemand(BigDecimal current, int unitsSold, int potential) {
        double value = current.doubleValue();
        if (unitsSold <= 0) {
            value = value * (1.0 - GameConstants.DEMAND_DECAY);
        } else if (potential > 0) {
            double fillRatio = Math.min(1.5, (double) unitsSold / potential);
            value = value + GameConstants.DEMAND_ADAPTATION_STEP * (fillRatio - GameConstants.DEMAND_TARGET_RATIO);
        }
        value = clamp(value, GameConstants.DEMAND_MIN, GameConstants.DEMAND_MAX);
        return BigDecimal.valueOf(value).setScale(4, RoundingMode.HALF_UP);
    }

    private double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}