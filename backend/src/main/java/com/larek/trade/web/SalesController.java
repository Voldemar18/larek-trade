package com.larek.trade.web;

import com.larek.trade.common.PageResponse;
import com.larek.trade.domain.Sale;
import com.larek.trade.repository.SaleItemRepository;
import com.larek.trade.repository.SaleRepository;
import com.larek.trade.service.SalesService;
import com.larek.trade.web.dto.SaleDto;
import com.larek.trade.web.dto.SalesSummaryDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Tag(name = "Продажи", description = "История продаж и статистика")
public class SalesController {

    private final SaleRepository saleRepository;
    private final SaleItemRepository saleItemRepository;
    private final SalesService salesService;

    public SalesController(SaleRepository saleRepository, SaleItemRepository saleItemRepository,
                           SalesService salesService) {
        this.saleRepository = saleRepository;
        this.saleItemRepository = saleItemRepository;
        this.salesService = salesService;
    }

    @GetMapping("/players/{playerId}/sales")
    @Operation(summary = "История продаж игрока")
    public PageResponse<SaleDto> sales(@PathVariable Long playerId,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "20") int size) {
        return PageResponse.of(
                saleRepository.findByPlayerIdOrderByOccurredAtDesc(playerId,
                        PageRequest.of(page, Math.min(size, 100))),
                this::toDto);
    }

    @GetMapping("/stores/{storeId}/sales")
    @Operation(summary = "История продаж магазина")
    public PageResponse<SaleDto> storeSales(@PathVariable Long storeId,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        return PageResponse.of(
                saleRepository.findByStoreIdOrderByOccurredAtDesc(storeId,
                        PageRequest.of(page, Math.min(size, 100))),
                this::toDto);
    }

    @GetMapping("/stores/{storeId}/sales/summary")
    @Operation(summary = "Сводка продаж магазина по дням")
    public SalesSummaryDto summary(@PathVariable Long storeId,
                                   @RequestParam(defaultValue = "1") int fromDay,
                                   @RequestParam(defaultValue = "9999") int toDay) {
        return salesService.summary(storeId, fromDay, toDay);
    }

    private SaleDto toDto(Sale sale) {
        var items = saleItemRepository.findBySaleIdWithProduct(sale.getId()).stream()
                .map(i -> new SaleDto.SaleItemDto(i.getProduct().getId(), i.getProduct().getName(),
                        i.getQuantity(), i.getUnitPrice(), i.getLineTotal()))
                .toList();
        return new SaleDto(sale.getId(), sale.getGameDay(), sale.getOccurredAt(),
                sale.getGrossAmount(), sale.getCostAmount(), sale.getProfit(),
                sale.getItemsCount(), sale.getCustomers(), sale.getStore().getName(),
                sale.getStore().getId(), sale.getSource(), items);
    }
}