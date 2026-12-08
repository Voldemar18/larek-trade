package com.larek.trade.web;

import com.larek.trade.common.PageResponse;
import com.larek.trade.service.StoreService;
import com.larek.trade.web.dto.AssortmentRequest;
import com.larek.trade.web.dto.OpenStoreRequest;
import com.larek.trade.web.dto.StoreDto;
import com.larek.trade.web.dto.StoreSlotDto;
import com.larek.trade.web.dto.UpgradeOptionDto;
import com.larek.trade.web.dto.UpgradeRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api")
@Tag(name = "Магазины", description = "Открытие, улучшения, ассортимент")
public class StoreController {

    private final StoreService storeService;

    public StoreController(StoreService storeService) {
        this.storeService = storeService;
    }

    @GetMapping("/players/{playerId}/stores")
    @Operation(summary = "Магазины игрока")
    public List<StoreDto> list(@PathVariable Long playerId) {
        return storeService.list(playerId);
    }

    @GetMapping("/players/{playerId}/stores/{storeId}")
    @Operation(summary = "Информация о магазине")
    public StoreDto get(@PathVariable Long playerId, @PathVariable Long storeId) {
        return storeService.get(playerId, storeId);
    }

    @GetMapping("/players/{playerId}/store-slots")
    @Operation(summary = "Свободные помещения под магазин")
    public List<StoreSlotDto> slots(@PathVariable Long playerId,
                                    @RequestParam(required = false) String district) {
        return storeService.slots(district);
    }

    @PostMapping("/players/{playerId}/stores")
    @Operation(summary = "Открыть новый магазин")
    public StoreDto open(@PathVariable Long playerId, @Valid @RequestBody OpenStoreRequest request) {
        return storeService.openStore(playerId, request);
    }

    @PostMapping("/players/{playerId}/stores/{storeId}/assortment")
    @Operation(summary = "Добавить или изменить товар в ассортименте")
    public StoreDto assortment(@PathVariable Long playerId, @PathVariable Long storeId,
                               @Valid @RequestBody AssortmentRequest request) {
        return storeService.addToAssortment(playerId, storeId, request.productId(),
                request.sellingPrice(), request.active());
    }

    @PostMapping("/players/{playerId}/stores/{storeId}/status")
    @Operation(summary = "Открыть или закрыть магазин")
    public StoreDto status(@PathVariable Long playerId, @PathVariable Long storeId,
                           @RequestParam boolean open) {
        return storeService.setStoreStatus(playerId, storeId, open);
    }

    @GetMapping("/players/{playerId}/stores/{storeId}/upgrades")
    @Operation(summary = "Доступные улучшения")
    public List<UpgradeOptionDto> upgrades(@PathVariable Long playerId, @PathVariable Long storeId) {
        return storeService.upgradeOptions(playerId, storeId);
    }

    @PostMapping("/players/{playerId}/stores/{storeId}/upgrades")
    @Operation(summary = "Купить улучшение")
    public StoreDto upgrade(@PathVariable Long playerId, @PathVariable Long storeId,
                            @Valid @RequestBody UpgradeRequest request) {
        return storeService.applyUpgrade(playerId, storeId, request.type());
    }
}