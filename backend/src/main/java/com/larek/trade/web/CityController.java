package com.larek.trade.web;

import com.larek.trade.service.CityService;
import com.larek.trade.web.dto.CityLayoutDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/city")
@Tag(name = "Город", description = "Районы и раскладка зданий для 3D-мира")
public class CityController {

    private final CityService cityService;

    public CityController(CityService cityService) {
        this.cityService = cityService;
    }

    @GetMapping("/layout")
    @Operation(summary = "Раскладка города: районы и здания")
    public CityLayoutDto layout(@RequestParam(required = false) Long playerId) {
        return cityService.getLayout(playerId);
    }
}