package com.larek.trade.integration;

import com.larek.trade.domain.Product;
import com.larek.trade.domain.Store;
import com.larek.trade.domain.Supplier;
import com.larek.trade.domain.SupplierOffer;
import com.larek.trade.exception.ApiException;
import com.larek.trade.exception.InsufficientFundsException;
import com.larek.trade.repository.SupplyRepository;
import com.larek.trade.service.SupplierService;
import com.larek.trade.service.SupplyService;
import com.larek.trade.service.WarehouseService;
import com.larek.trade.support.AbstractIntegrationTest;
import com.larek.trade.web.dto.CreateSupplyRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Поставки и закупки")
class SupplyServiceTest extends AbstractIntegrationTest {

    @Autowired
    private SupplyService supplyService;

    @Autowired
    private SupplierService supplierService;

    @Autowired
    private WarehouseService warehouseService;

    @Autowired
    private SupplyRepository supplyRepository;

    private Store store;
    private Supplier supplier;
    private List<SupplierOffer> offers;

    @BeforeEach
    void setUp() {
        store = storeRepository.findByPlayerIdOrderByIdAsc(player.getId()).get(0);
        supplier = supplierRepository.findAllByOrderByIdAsc().stream()
                .filter(s -> !supplierService.offers(s.getId()).isEmpty())
                .findFirst()
                .orElseThrow();
        offers = supplierService.offers(supplier.getId()).stream()
                .map(o -> supplierService.findOffer(supplier.getId(), o.productId()).orElseThrow())
                .toList();
    }

    private CreateSupplyRequest request(int quantity) {
        return new CreateSupplyRequest(supplier.getId(),
                List.of(new CreateSupplyRequest.Line(offers.get(0).getProduct().getId(), quantity)),
                true);
    }

    @Test
    @DisplayName("Поставка увеличивает остаток и списывает деньги")
    void supplyIncreasesStockAndDebits() {
        long before = warehouseService.totalUnits(store.getId());
        BigDecimal balanceBefore = player.getBalance();
        int quantity = Math.max(offers.get(0).getMinQuantity(), 25);

        var dto = supplyService.createSupply(player.getId(), store.getId(), request(quantity), "MANUAL");

        assertThat(dto.status()).isEqualTo("DELIVERED");
        assertThat(warehouseService.totalUnits(store.getId())).isEqualTo(before + quantity);
        assertThat(playerRepository.findById(player.getId()).orElseThrow().getBalance()).isLessThan(balanceBefore);
    }

    @Test
    @DisplayName("Стоимость поставки равна товару плюс доставка")
    void totalCostEqualsGoodsPlusDelivery() {
        var dto = supplyService.createSupply(player.getId(), store.getId(), request(30), "MANUAL");

        assertThat(dto.goodsCost().add(dto.deliveryFee())).isEqualByComparingTo(dto.totalCost());
    }

    @Test
    @DisplayName("Поставка сохраняется в историю")
    void supplyIsPersisted() {
        var dto = supplyService.createSupply(player.getId(), store.getId(), request(30), "MANUAL");

        var found = supplyRepository.findById(dto.id());
        assertThat(found).isPresent();
        assertThat(found.get().getStatus().name()).isEqualTo("DELIVERED");
    }

    @Test
    @DisplayName("Поставка ниже минимальной суммы отклоняется")
    void belowMinimumOrderValueRejected() {
        Supplier expensive = supplierRepository.findAllByOrderByIdAsc().stream()
                .filter(s -> s.getMinOrderValue().compareTo(new BigDecimal("3000")) > 0)
                .findFirst()
                .orElse(null);
        if (expensive == null) {
            return;
        }
        var offer = supplierService.offers(expensive.getId()).get(0);
        assertThatThrownBy(() -> supplyService.createSupply(player.getId(), store.getId(),
                new CreateSupplyRequest(expensive.getId(),
                        List.of(new CreateSupplyRequest.Line(offer.productId(), 1)), true), "MANUAL"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Минимальная сумма заказа");
    }

    @Test
    @DisplayName("Закупка без денег отклоняется, остатки не меняются")
    void insufficientFundsRejected() {
        long before = warehouseService.totalUnits(store.getId());
        player.setBalance(new BigDecimal("1.00"));
        playerRepository.save(player);

        assertThatThrownBy(() -> supplyService.createSupply(player.getId(), store.getId(),
                request(50), "MANUAL"))
                .isInstanceOf(InsufficientFundsException.class);

        assertThat(warehouseService.totalUnits(store.getId())).isEqualTo(before);
    }

    @Test
    @DisplayName("Заказ сверх вместимости склада отклоняется")
    void exceedsCapacityRejected() {
        var warehouse = warehouseService.requireWarehouse(store.getId());
        int tooMany = warehouse.getCapacity() + 100;

        assertThatThrownBy(() -> supplyService.createSupply(player.getId(), store.getId(),
                request(tooMany), "MANUAL"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Склад не вместит");
    }

    @Test
    @DisplayName("Товар без предложения у поставщика отклоняется")
    void offerNotAvailableRejected() {
        Product other = productRepository.findByActiveTrueOrderByNameAsc().stream()
                .filter(p -> supplierService.findOffer(supplier.getId(), p.getId()).isEmpty())
                .findFirst()
                .orElse(null);
        if (other == null) {
            return;
        }
        assertThatThrownBy(() -> supplyService.createSupply(player.getId(), store.getId(),
                new CreateSupplyRequest(supplier.getId(),
                        List.of(new CreateSupplyRequest.Line(other.getId(), 5)), true), "MANUAL"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    @DisplayName("История поставок доступна с пагинацией")
    void supplyHistoryIsPaginated() {
        supplyService.createSupply(player.getId(), store.getId(), request(20), "MANUAL");
        supplyService.createSupply(player.getId(), store.getId(), request(20), "MANUAL");

        var page = supplyService.listForStore(player.getId(), store.getId(),
                org.springframework.data.domain.PageRequest.of(0, 10));

        assertThat(page.content()).isNotEmpty();
        assertThat(page.totalElements()).isGreaterThanOrEqualTo(2);
    }
}