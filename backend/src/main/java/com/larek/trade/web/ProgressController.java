package com.larek.trade.web;

import com.larek.trade.service.ProgressService;
import com.larek.trade.web.dto.ProgressDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Tag(name = "Прогресс", description = "Уровни, опыт и этапы развития")
public class ProgressController {

    private final ProgressService progressService;

    public ProgressController(ProgressService progressService) {
        this.progressService = progressService;
    }

    @GetMapping("/players/{playerId}/progress")
    @Operation(summary = "Прогресс игрока")
    public ProgressDto progress(@PathVariable Long playerId) {
        return progressService.getProgress(playerId);
    }
}