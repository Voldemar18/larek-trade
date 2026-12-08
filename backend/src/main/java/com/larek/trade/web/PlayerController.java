package com.larek.trade.web;

import com.larek.trade.service.PlayerService;
import com.larek.trade.web.dto.CreatePlayerRequest;
import com.larek.trade.web.dto.GameStateDto;
import com.larek.trade.web.dto.PlayerDto;
import com.larek.trade.web.dto.PositionUpdateRequest;
import com.larek.trade.web.dto.WithdrawRequest;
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

import java.util.List;

@RestController
@RequestMapping("/api/players")
@Tag(name = "Игрок", description = "Создание игрока, состояние, позиция в городе")
public class PlayerController {

    private final PlayerService playerService;

    public PlayerController(PlayerService playerService) {
        this.playerService = playerService;
    }

    @PostMapping
    @Operation(summary = "Создать нового игрока со стартовым ларьком")
    public GameStateDto create(@Valid @RequestBody CreatePlayerRequest request) {
        return playerService.createPlayer(request);
    }

    @GetMapping
    @Operation(summary = "Список игроков")
    public List<PlayerDto> list() {
        return playerService.listPlayers();
    }

    @GetMapping("/{playerId}/state")
    @Operation(summary = "Полное состояние игры игрока")
    public GameStateDto state(@PathVariable Long playerId) {
        return playerService.getState(playerId);
    }

    @PutMapping("/{playerId}/position")
    @Operation(summary = "Сохранить позицию игрока в городе")
    public PlayerDto position(@PathVariable Long playerId, @Valid @RequestBody PositionUpdateRequest request) {
        return playerService.updatePosition(playerId, request);
    }

    @PostMapping("/{playerId}/stores/{storeId}/enter")
    @Operation(summary = "Войти внутрь магазина")
    public PlayerDto enter(@PathVariable Long playerId, @PathVariable Long storeId) {
        return playerService.enterStore(playerId, storeId);
    }

    @PostMapping("/{playerId}/exit-interior")
    @Operation(summary = "Выйти из магазина в город")
    public PlayerDto exit(@PathVariable Long playerId) {
        return playerService.exitStore(playerId);
    }

    @PostMapping("/{playerId}/withdraw")
    @Operation(summary = "Вывести средства из оборота")
    public PlayerDto withdraw(@PathVariable Long playerId, @Valid @RequestBody WithdrawRequest request) {
        return playerService.withdraw(playerId, request.amount());
    }
}