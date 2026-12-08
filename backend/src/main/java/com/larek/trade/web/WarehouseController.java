package com.larek.trade.web;

import com.larek.trade.service.WarehouseService;
import com.larek.trade.web.dto.StockSettingsRequest;
import com.larek.trade.web.dto.TransferRequest;
import com.larek.trade.web.dto.WarehouseItemDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@Tag(name = "Склад", description = "Остатки, лимиты, перемещение товаров")
public class WarehouseController {

    private final WarehouseService warehouseService;

    public WarehouseController(WarehouseService warehouseService) {
        this.warehouseService = warehouseService;
    }

    @GetMapping("/stores/{storeId}/warehouse")
    @Operation(summary = "Позиции склада магазина")
    public List<WarehouseItemDto> items(@PathVariable Long storeId) {
        return warehouseService.items(storeId);
    }

    @PutMapping("/stores/{storeId}/warehouse/{productId}")
    @Operation(summary = "Настроить минимальный и максимальный запас")
    public WarehouseItemDto updateSettings(@PathVariable Long storeId, @PathVariable Long productId,
                                           @Valid @RequestBody StockSettingsRequest request) {
        return warehouseService.updateStockSettings(storeId, productId, request.minStock(), request.maxStock());
    }

    @PostMapping("/players/{playerId}/stores/{storeId}/transfer")
    @Operation(summary = "Переместить товар в другой магазин")
    public ResponseEntity<Map<String, String>> transfer(@PathVariable Long playerId,
                                                        @PathVariable Long storeId,
                                                        @Valid @RequestBody TransferRequest request) {
        warehouseService.transfer(playerId, storeId, request.toStoreId(), request.productId(), request.quantity());
        return ResponseEntity.ok(Map.of("status", "ok"));
    }
}