package com.larek.trade.web.dto;

import java.util.List;

public record CityLayoutDto(
        List<DistrictDto> districts,
        List<BuildingDto> buildings,
        CityConfigDto config
) {
    public record CityConfigDto(double size, double roadWidth, double blockSize, double sidewalkWidth, double spawnX,
                                double spawnZ) {
    }
}