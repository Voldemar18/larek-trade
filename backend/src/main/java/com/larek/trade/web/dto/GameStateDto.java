package com.larek.trade.web.dto;

import java.util.List;

public record GameStateDto(
        PlayerDto player,
        ProgressDto progress,
        List<StoreDto> stores,
        List<DistrictDto> districts,
        long unreadNotifications,
        int gameDay,
        boolean clockEnabled,
        int tickSeconds
) {
}