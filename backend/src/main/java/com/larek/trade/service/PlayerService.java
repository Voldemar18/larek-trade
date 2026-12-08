package com.larek.trade.service;

import com.larek.trade.common.Money;
import com.larek.trade.domain.District;
import com.larek.trade.domain.GameProgress;
import com.larek.trade.domain.Player;
import com.larek.trade.domain.Store;
import com.larek.trade.domain.enums.TransactionType;
import com.larek.trade.exception.ApiException;
import com.larek.trade.repository.DistrictRepository;
import com.larek.trade.repository.GameProgressRepository;
import com.larek.trade.repository.PlayerRepository;
import com.larek.trade.repository.StoreRepository;
import com.larek.trade.web.dto.CreatePlayerRequest;
import com.larek.trade.web.dto.GameStateDto;
import com.larek.trade.web.dto.PlayerDto;
import com.larek.trade.web.dto.PositionUpdateRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Service
@Transactional
public class PlayerService {

    private static final Logger log = LoggerFactory.getLogger(PlayerService.class);

    private final PlayerRepository playerRepository;
    private final DistrictRepository districtRepository;
    private final StoreRepository storeRepository;
    private final GameProgressRepository progressRepository;
    private final FinanceService financeService;
    private final ProgressService progressService;
    private final StoreService storeService;
    private final CityService cityService;
    private final NotificationService notificationService;
    private final com.larek.trade.config.GameProperties properties;

    public PlayerService(PlayerRepository playerRepository,
                         DistrictRepository districtRepository,
                         StoreRepository storeRepository,
                         GameProgressRepository progressRepository,
                         FinanceService financeService,
                         ProgressService progressService,
                         StoreService storeService,
                         CityService cityService,
                         NotificationService notificationService,
                         com.larek.trade.config.GameProperties properties) {
        this.playerRepository = playerRepository;
        this.districtRepository = districtRepository;
        this.storeRepository = storeRepository;
        this.progressRepository = progressRepository;
        this.financeService = financeService;
        this.progressService = progressService;
        this.storeService = storeService;
        this.cityService = cityService;
        this.notificationService = notificationService;
        this.properties = properties;
    }

    /**
     * Создание нового игрока: капитал, прогресс и стартовый ларёк.
     */
    public GameStateDto createPlayer(CreatePlayerRequest request) {
        String name = request.name().trim();
        if (playerRepository.findByName(name).isPresent()) {
            throw ApiException.conflict("NAME_TAKEN", "Игрок с таким именем уже существует");
        }
        cityService.ensureCityGenerated();

        Player player = new Player();
        player.setName(name);
        player.setBalance(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        player.setLevel(1);
        player.setExperience(0);
        player.setGameDay(1);
        player.setCreatedAt(Instant.now());
        player.setLastPlayedAt(Instant.now());

        District startDistrict = districtRepository.findByCode("OLDTOWN")
                .or(() -> districtRepository.findAllByOrderByIdAsc().stream().findFirst())
                .orElseThrow(() -> ApiException.notFound("DISTRICT_NOT_FOUND", "Районы не настроены"));
        player.setCurrentDistrict(startDistrict);
        // Появление на перекрёстке: так игрок гарантированно не окажется внутри здания.
        double spawnX = CityService.nearestRoad(
                (startDistrict.getMinX().doubleValue() + startDistrict.getMaxX().doubleValue()) / 2);
        double spawnZ = CityService.nearestRoad(
                (startDistrict.getMinZ().doubleValue() + startDistrict.getMaxZ().doubleValue()) / 2);
        player.setPositionX(BigDecimal.valueOf(spawnX).setScale(2, RoundingMode.HALF_UP));
        player.setPositionZ(BigDecimal.valueOf(spawnZ).setScale(2, RoundingMode.HALF_UP));
        player.setPositionY(BigDecimal.ZERO);
        Player saved = playerRepository.save(player);

        progressService.createProgress(saved);

        financeService.credit(saved, null, TransactionType.INITIAL_CAPITAL, GameConstants.STARTING_CAPITAL,
                "PLAYER", saved.getId(), "Стартовый капитал", 1);

        Store starter = storeService.createStarterStore(saved);
        notificationService.notify(saved, starter, com.larek.trade.domain.enums.NotificationSeverity.INFO,
                "WELCOME",
                "Добро пожаловать! Ваш ларёк в районе " + startDistrict.getName()
                        + " уже работает. Закупите товар и следите за остатками.", 1);
        log.info("Player {} created with starter store {}", saved.getName(), starter.getId());
        return getState(saved.getId());
    }

    @Transactional(readOnly = true)
    public Player requirePlayer(Long playerId) {
        return playerRepository.findById(playerId)
                .orElseThrow(() -> ApiException.notFound("PLAYER_NOT_FOUND", "Игрок не найден"));
    }

    @Transactional(readOnly = true)
    public Optional<Player> findFirstPlayer() {
        return playerRepository.findAll().stream().findFirst();
    }

    @Transactional(readOnly = true)
    public List<PlayerDto> listPlayers() {
        return playerRepository.findAll().stream().map(this::toDto).toList();
    }

    public GameStateDto getState(Long playerId) {
        Player player = requirePlayer(playerId);
        player.setLastPlayedAt(Instant.now());
        playerRepository.save(player);

        GameProgress progress = progressService.requireProgress(playerId);
        List<Store> stores = storeRepository.findByPlayerIdOrderByIdAsc(playerId);

        long unread = notificationService.unreadCount(playerId);
        var layout = cityService.getLayout(playerId);

        return new GameStateDto(toDto(player), progressService.getProgress(playerId),
                stores.stream().map(storeService::toDto).toList(),
                layout.districts(), unread, player.getGameDay(),
                properties.getClock().isEnabled(), properties.getClock().getTickSeconds());
    }

    public PlayerDto updatePosition(Long playerId, PositionUpdateRequest request) {
        Player player = requirePlayer(playerId);
        player.setPositionX(BigDecimal.valueOf(request.x()).setScale(2, RoundingMode.HALF_UP));
        player.setPositionY(BigDecimal.valueOf(request.y()).setScale(2, RoundingMode.HALF_UP));
        player.setPositionZ(BigDecimal.valueOf(request.z()).setScale(2, RoundingMode.HALF_UP));
        if (request.cameraYaw() != null) {
            player.setCameraYaw(BigDecimal.valueOf(request.cameraYaw()).setScale(4, RoundingMode.HALF_UP));
        }
        District district = request.districtId() != null
                ? districtRepository.findById(request.districtId()).orElse(null)
                : cityService.resolveDistrict(request.x(), request.z()).orElse(null);
        if (district != null) {
            player.setCurrentDistrict(district);
        }
        player.setLastPlayedAt(Instant.now());
        playerRepository.save(player);
        return toDto(player);
    }

    /**
     * Вывод заработанных денег игроку (в терминах игры - вывод из оборота компании).
     */
    public PlayerDto withdraw(Long playerId, BigDecimal amount) {
        Player player = playerRepository.findByIdForUpdate(playerId)
                .orElseThrow(() -> ApiException.notFound("PLAYER_NOT_FOUND", "Игрок не найден"));
        BigDecimal normalized = Money.of(amount);
        if (normalized.signum() <= 0) {
            throw ApiException.badRequest("INVALID_AMOUNT", "Сумма должна быть положительной");
        }
        financeService.debit(player, null, TransactionType.WITHDRAWAL, normalized,
                "PLAYER", player.getId(), "Вывод средств владельцем", player.getGameDay());
        playerRepository.save(player);
        notificationService.notify(player, null, com.larek.trade.domain.enums.NotificationSeverity.INFO,
                "WITHDRAWAL", "Выведено " + normalized + " ₽ из оборота компании", player.getGameDay());
        return toDto(player);
    }

    /**
     * Игрок входит в свой магазин: сохраняем, что он внутри, чтобы после
     * перезагрузки страницы вернуть его в тот же интерьер.
     */
    public PlayerDto enterStore(Long playerId, Long storeId) {
        Player player = requirePlayer(playerId);
        Store store = storeRepository.findByIdAndPlayerId(storeId, playerId)
                .orElseThrow(() -> ApiException.notFound("STORE_NOT_FOUND", "Магазин не найден"));
        player.setInsideStore(store);
        player.setLastPlayedAt(Instant.now());
        playerRepository.save(player);
        return toDto(player);
    }

    /**
     * Игрок выходит из магазина обратно в город.
     */
    public PlayerDto exitStore(Long playerId) {
        Player player = requirePlayer(playerId);
        player.setInsideStore(null);
        player.setLastPlayedAt(Instant.now());
        playerRepository.save(player);
        return toDto(player);
    }
    public PlayerDto toDto(Player player) {
        District district = player.getCurrentDistrict();
        return new PlayerDto(player.getId(), player.getName(), Money.of(player.getBalance()),
                player.getLevel(), player.getExperience(), player.getGameDay(),
                district != null ? district.getId() : null,
                district != null ? district.getCode() : null,
                player.getPositionX().doubleValue(), player.getPositionY().doubleValue(),
                player.getPositionZ().doubleValue(), player.getCameraYaw().doubleValue(),
                player.getInsideStore() != null ? player.getInsideStore().getId() : null);
    }
}