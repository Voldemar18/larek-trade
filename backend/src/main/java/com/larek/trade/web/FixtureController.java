package com.larek.trade.web;

import com.larek.trade.service.FixtureService;
import com.larek.trade.web.dto.BuyFixtureRequest;
import com.larek.trade.web.dto.FixtureCatalogItemDto;
import com.larek.trade.web.dto.FixtureDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@Tag(name = "Обстановка магазина", description = "Полки, холодильники, касса и декор")
public class FixtureController {

    private final FixtureService fixtureService;

    public FixtureController(FixtureService fixtureService) {
        this.fixtureService = fixtureService;
    }

    @GetMapping("/players/{playerId}/stores/{storeId}/fixtures/catalog")
    @Operation(summary = "Каталог обстановки с ценами для магазина")
    public List<FixtureCatalogItemDto> catalog(@PathVariable Long playerId, @PathVariable Long storeId) {
        return fixtureService.catalog(playerId, storeId);
    }

    @GetMapping("/players/{playerId}/stores/{storeId}/fixtures")
    @Operation(summary = "Установленная обстановка магазина")
    public List<FixtureDto> list(@PathVariable Long playerId, @PathVariable Long storeId) {
        return fixtureService.list(playerId, storeId);
    }

    @PostMapping("/players/{playerId}/stores/{storeId}/fixtures")
    @Operation(summary = "Купить предмет обстановки")
    public FixtureDto buy(@PathVariable Long playerId, @PathVariable Long storeId,
                          @Valid @RequestBody BuyFixtureRequest request) {
        return fixtureService.buy(playerId, storeId, request.type());
    }

    @DeleteMapping("/players/{playerId}/stores/{storeId}/fixtures/{fixtureId}")
    @Operation(summary = "Продать предмет обстановки")
    public ResponseEntity<Map<String, String>> sell(@PathVariable Long playerId,
                                                    @PathVariable Long storeId,
                                                    @PathVariable Long fixtureId) {
        fixtureService.sell(playerId, storeId, fixtureId);
        return ResponseEntity.ok(Map.of("status", "ok"));
    }
}