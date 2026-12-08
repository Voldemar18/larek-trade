package com.larek.trade.web;

import com.larek.trade.common.PageResponse;
import com.larek.trade.service.SupplyService;
import com.larek.trade.web.dto.CreateSupplyRequest;
import com.larek.trade.web.dto.SupplyDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Tag(name = "Поставки", description = "Оформление и история закупок")
public class SupplyController {

    private final SupplyService supplyService;

    public SupplyController(SupplyService supplyService) {
        this.supplyService = supplyService;
    }

    @PostMapping("/players/{playerId}/stores/{storeId}/supplies")
    @Operation(summary = "Оформить поставку в магазин")
    public SupplyDto create(@PathVariable Long playerId, @PathVariable Long storeId,
                            @Valid @RequestBody CreateSupplyRequest request) {
        return supplyService.createSupply(playerId, storeId, request, "MANUAL");
    }

    @GetMapping("/players/{playerId}/stores/{storeId}/supplies")
    @Operation(summary = "История поставок магазина")
    public PageResponse<SupplyDto> listForStore(@PathVariable Long playerId, @PathVariable Long storeId,
                                                @RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "20") int size) {
        return supplyService.listForStore(playerId, storeId, PageRequest.of(page, Math.min(size, 100)));
    }

    @GetMapping("/players/{playerId}/supplies")
    @Operation(summary = "Все поставки игрока")
    public PageResponse<SupplyDto> listForPlayer(@PathVariable Long playerId,
                                                 @RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "20") int size) {
        return supplyService.listForPlayer(playerId, PageRequest.of(page, Math.min(size, 100)));
    }
}