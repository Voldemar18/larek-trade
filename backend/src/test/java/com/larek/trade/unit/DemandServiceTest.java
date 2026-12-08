package com.larek.trade.unit;

import com.larek.trade.domain.District;
import com.larek.trade.domain.Product;
import com.larek.trade.domain.ProductCategory;
import com.larek.trade.domain.StoreProduct;
import com.larek.trade.service.DemandService;
import com.larek.trade.service.GameConstants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Математика спроса")
class DemandServiceTest {

    private DemandService demandService;
    private Product product;
    private District district;
    private StoreProduct storeProduct;

    @BeforeEach
    void setUp() {
        demandService = new DemandService();

        ProductCategory category = new ProductCategory();
        category.setCode("FOOD");
        category.setBaseDemand(new BigDecimal("1.2"));

        product = new Product();
        product.setId(1L);
        product.setName("Хлеб");
        product.setCategory(category);
        product.setRetailPrice(new BigDecimal("100.00"));
        product.setBaseDemand(new BigDecimal("1.0"));
        product.setPriceElasticity(new BigDecimal("1.5"));

        district = new District();
        district.setCode("MARKET");
        district.setPreferenceProfile("FOOD,DRINKS");
        district.setFootTraffic(new BigDecimal("100.0"));

        storeProduct = new StoreProduct();
        storeProduct.setProduct(product);
        storeProduct.setDemandMultiplier(BigDecimal.ONE);
    }

    @Test
    @DisplayName("Снижение цены повышает спрос")
    void lowerPriceIncreasesDemand() {
        double atReference = demandService.priceFactor(product, new BigDecimal("100.00"));
        double cheaper = demandService.priceFactor(product, new BigDecimal("80.00"));
        assertThat(atReference).isEqualTo(1.0);
        assertThat(cheaper).isGreaterThan(atReference);
    }

    @Test
    @DisplayName("Рост цены снижает спрос, но не обнуляет его")
    void higherPriceDecreasesDemandButStaysPositive() {
        double expensive = demandService.priceFactor(product, new BigDecimal("200.00"));
        assertThat(expensive).isLessThan(1.0);
        assertThat(expensive).isGreaterThan(0.0);
    }

    @Test
    @DisplayName("Фактор цены ограничен сверху и снизу")
    void priceFactorIsClamped() {
        double almostFree = demandService.priceFactor(product, new BigDecimal("0.02"));
        assertThat(almostFree).isLessThanOrEqualTo(3.0);
        double insane = demandService.priceFactor(product, new BigDecimal("100000.00"));
        assertThat(insane).isGreaterThanOrEqualTo(0.15);
    }

    @Test
    @DisplayName("Район с предпочтением категории даёт больший вес спроса")
    void preferredCategoryHasHigherWeight() {
        double weight = demandService.demandWeight(storeProduct, district, 1.0);

        District other = new District();
        other.setCode("BUSINESS");
        other.setPreferenceProfile("ELECTRONICS");
        double otherWeight = demandService.demandWeight(storeProduct, other, 1.0);

        assertThat(weight).isGreaterThan(otherWeight);
    }

    @Test
    @DisplayName("Индекс спроса растёт при высоких продажах и падает без них")
    void adaptsDemandFromHistory() {
        BigDecimal base = BigDecimal.ONE;

        BigDecimal hot = demandService.adaptDemand(base, 50, 60);
        assertThat(hot).isGreaterThan(base);

        BigDecimal cold = demandService.adaptDemand(base, 0, 60);
        assertThat(cold).isLessThan(base);
    }

    @Test
    @DisplayName("Индекс спроса не выходит за допустимые границы")
    void demandIndexIsBounded() {
        BigDecimal value = BigDecimal.ONE;
        for (int i = 0; i < 200; i++) {
            value = demandService.adaptDemand(value, 100, 10);
        }
        assertThat(value.doubleValue()).isLessThanOrEqualTo(GameConstants.DEMAND_MAX);

        value = BigDecimal.ONE;
        for (int i = 0; i < 200; i++) {
            value = demandService.adaptDemand(value, 0, 100);
        }
        assertThat(value.doubleValue()).isGreaterThanOrEqualTo(GameConstants.DEMAND_MIN);
    }

    @Test
    @DisplayName("Джиттер детерминирован для одного дня и товара")
    void jitterIsDeterministic() {
        double first = demandService.jitter(5, 3L);
        double second = demandService.jitter(5, 3L);
        assertThat(first).isEqualTo(second);
        assertThat(first).isBetween(0.85, 1.15);
    }

    @Test
    @DisplayName("Выходные дают больше покупателей")
    void weekendHasHigherTraffic() {
        assertThat(demandService.dayFactor(0)).isGreaterThan(demandService.dayFactor(3));
        assertThat(demandService.dayFactor(6)).isGreaterThan(demandService.dayFactor(2));
    }

    @Test
    @DisplayName("Потенциал продаж растёт с проходимостью района")
    void potentialGrowsWithFootTraffic() {
        District busy = new District();
        busy.setFootTraffic(new BigDecimal("200.0"));
        District quiet = new District();
        quiet.setFootTraffic(new BigDecimal("50.0"));

        double busyPotential = demandService.potentialUnits(busy, 1.0, 1.0, 1.0);
        double quietPotential = demandService.potentialUnits(quiet, 1.0, 1.0, 1.0);

        assertThat(busyPotential).isGreaterThan(quietPotential * 3);
    }
}