package com.larek.trade.web;

import com.larek.trade.common.PageResponse;
import com.larek.trade.service.NotificationService;
import com.larek.trade.web.dto.NotificationDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api")
@Tag(name = "Уведомления", description = "Игровые уведомления")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping("/players/{playerId}/notifications")
    @Operation(summary = "Список уведомлений")
    public PageResponse<NotificationDto> list(@PathVariable Long playerId,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        return PageResponse.of(
                notificationService.list(playerId, PageRequest.of(page, Math.min(size, 100))),
                dto -> dto);
    }

    @GetMapping("/players/{playerId}/notifications/unread")
    @Operation(summary = "Количество непрочитанных уведомлений")
    public Map<String, Long> unread(@PathVariable Long playerId) {
        return Map.of("unread", notificationService.unreadCount(playerId));
    }

    @PostMapping("/players/{playerId}/notifications/read")
    @Operation(summary = "Отметить все уведомления прочитанными")
    public Map<String, Integer> markRead(@PathVariable Long playerId) {
        return Map.of("updated", notificationService.markAllRead(playerId));
    }
}