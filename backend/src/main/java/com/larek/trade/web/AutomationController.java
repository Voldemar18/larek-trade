package com.larek.trade.web;

import com.larek.trade.service.AutomationService;
import com.larek.trade.web.dto.AutomationDto;
import com.larek.trade.web.dto.UpdateAutomationRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api")
@Tag(name = "Автоматизация", description = "Автоматические закупки")
public class AutomationController {

    private final AutomationService automationService;

    public AutomationController(AutomationService automationService) {
        this.automationService = automationService;
    }

    @GetMapping("/players/{playerId}/stores/{storeId}/automation")
    @Operation(summary = "Настройки автоматизации магазина")
    public AutomationDto get(@PathVariable Long playerId, @PathVariable Long storeId) {
        return automationService.get(playerId, storeId);
    }

    @PutMapping("/players/{playerId}/stores/{storeId}/automation")
    @Operation(summary = "Изменить настройки автоматизации")
    public AutomationDto update(@PathVariable Long playerId, @PathVariable Long storeId,
                                @Valid @RequestBody UpdateAutomationRequest request) {
        return automationService.update(playerId, storeId, request);
    }

    @PostMapping("/players/{playerId}/stores/{storeId}/automation/run")
    @Operation(summary = "Запустить автозакупку немедленно")
    public Map<String, Object> run(@PathVariable Long playerId, @PathVariable Long storeId) {
        return Map.of("orders", automationService.runNow(playerId, storeId));
    }
}