package com.larek.trade.service;

import com.larek.trade.common.Money;
import com.larek.trade.domain.GameProgress;
import com.larek.trade.domain.Player;
import com.larek.trade.domain.Store;
import com.larek.trade.exception.ApiException;
import com.larek.trade.repository.GameProgressRepository;
import com.larek.trade.repository.PlayerRepository;
import com.larek.trade.repository.StoreRepository;
import com.larek.trade.web.dto.ProgressDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Прогрессия бизнеса: опыт, уровни, разблокировка возможностей и этапы развития.
 */
@Service
@Transactional
public class ProgressService {

    private final GameProgressRepository progressRepository;
    private final PlayerRepository playerRepository;
    private final StoreRepository storeRepository;

    public ProgressService(GameProgressRepository progressRepository,
                           PlayerRepository playerRepository,
                           StoreRepository storeRepository) {
        this.progressRepository = progressRepository;
        this.playerRepository = playerRepository;
        this.storeRepository = storeRepository;
    }

    public GameProgress createProgress(Player player) {
        GameProgress progress = new GameProgress();
        progress.setPlayer(player);
        progress.setLevel(1);
        progress.setExperience(0);
        progress.setUnlockedFeatures("BASIC");
        progress.setUpdatedAt(Instant.now());
        return progressRepository.save(progress);
    }

    public GameProgress requireProgress(Long playerId) {
        return progressRepository.findByPlayerId(playerId)
                .orElseThrow(() -> ApiException.notFound("PROGRESS_NOT_FOUND", "Прогресс игрока не найден"));
    }

    /**
     * Начисление опыта с пересчётом уровня.
     */
    public void addExperience(Player player, int amount) {
        if (amount <= 0) {
            return;
        }
        GameProgress progress = requireProgress(player.getId());
        int totalXp = player.getExperience() + amount;
        int level = player.getLevel();
        int threshold = GameConstants.experienceForLevel(level);
        while (totalXp >= threshold && level < GameConstants.MAX_LEVEL) {
            totalXp -= threshold;
            level++;
            threshold = GameConstants.experienceForLevel(level);
        }
        if (level >= GameConstants.MAX_LEVEL) {
            totalXp = Math.min(totalXp, threshold - 1);
        }
        player.setLevel(level);
        player.setExperience(totalXp);
        progress.setLevel(level);
        progress.setExperience(totalXp);
        progress.setUnlockedFeatures(String.join(",", unlockCodes(level)));
        progress.setUpdatedAt(Instant.now());
        progressRepository.save(progress);
        playerRepository.save(player);
    }

    public void registerSale(Player player, BigDecimal revenue, BigDecimal profit) {
        GameProgress progress = requireProgress(player.getId());
        progress.setTotalRevenue(Money.of(progress.getTotalRevenue().add(revenue)));
        progress.setTotalProfit(Money.of(progress.getTotalProfit().add(profit)));
        progress.setTotalSalesCount(progress.getTotalSalesCount() + 1);
        progress.setUpdatedAt(Instant.now());
        progressRepository.save(progress);
    }

    public void registerStoreOpened(Player player) {
        GameProgress progress = requireProgress(player.getId());
        progress.setStoresOpened(progress.getStoresOpened() + 1);
        progress.setUpdatedAt(Instant.now());
        progressRepository.save(progress);
        addExperience(player, GameConstants.XP_PER_STORE);
    }

    public void registerUpgrade(Player player) {
        GameProgress progress = requireProgress(player.getId());
        progress.setUpgradesBought(progress.getUpgradesBought() + 1);
        progress.setUpdatedAt(Instant.now());
        progressRepository.save(progress);
        addExperience(player, GameConstants.XP_PER_UPGRADE);
    }

    public static List<String> unlockCodes(int level) {
        List<String> codes = new ArrayList<>();
        codes.add("BASIC");
        if (level >= 2) {
            codes.add("AUTOMATION");
        }
        if (level >= 3) {
            codes.add("TRANSFER");
        }
        if (level >= 4) {
            codes.add("MULTI_DISTRICT");
        }
        if (level >= 6) {
            codes.add("CHAIN");
        }
        if (level >= 8) {
            codes.add("EMPIRE");
        }
        return codes;
    }

    @Transactional(readOnly = true)
    public ProgressDto getProgress(Long playerId) {
        Player player = playerRepository.findById(playerId)
                .orElseThrow(() -> ApiException.notFound("PLAYER_NOT_FOUND", "Игрок не найден"));
        GameProgress progress = requireProgress(playerId);
        List<Store> stores = storeRepository.findByPlayerIdOrderByIdAsc(playerId);

        Set<String> districts = new HashSet<>();
        stores.forEach(s -> districts.add(s.getDistrict().getCode()));

        int threshold = GameConstants.experienceForLevel(player.getLevel());
        int toNext = Math.max(0, threshold - player.getExperience());

        List<ProgressDto.MilestoneDto> milestones = List.of(
                milestone("FIRST_STORE", "Первый ларёк", "Откройте свою первую торговую точку",
                        !stores.isEmpty(), true),
                milestone("SECOND_STORE", "Второй магазин", "Откройте вторую точку, чтобы начать сеть",
                        stores.size() >= 2, player.getLevel() >= 2),
                milestone("AUTOMATION", "Автоматизация", "Настройте автоматические закупки",
                        progress.getUpgradesBought() > 0, player.getLevel() >= 2),
                milestone("THREE_DISTRICTS", "Три района", "Присутствуйте в трёх районах города",
                        districts.size() >= 3, player.getLevel() >= 4),
                milestone("FIVE_STORES", "Торговая сеть", "Откройте пять магазинов",
                        stores.size() >= 5, player.getLevel() >= 6),
                milestone("MILLION", "Крупный бизнес", "Заработайте 1 000 000 ₽ выручки",
                        progress.getTotalRevenue().compareTo(new BigDecimal("1000000")) >= 0,
                        player.getLevel() >= 8)
        );

        return new ProgressDto(player.getLevel(), player.getExperience(), toNext, levelTitle(player.getLevel()),
                Money.of(progress.getTotalRevenue()), Money.of(progress.getTotalProfit()),
                progress.getStoresOpened(), progress.getUpgradesBought(), progress.getTotalSalesCount(),
                unlockCodes(player.getLevel()), milestones);
    }

    private ProgressDto.MilestoneDto milestone(String code, String title, String description,
                                               boolean achieved, boolean unlocked) {
        return new ProgressDto.MilestoneDto(code, title, description, achieved, unlocked);
    }

    public static String levelTitle(int level) {
        return switch (level) {
            case 1 -> "Владелец ларька";
            case 2 -> "Мелкий предприниматель";
            case 3 -> "Владелец магазина";
            case 4 -> "Розничный торговец";
            case 5 -> "Управляющий сети";
            case 6 -> "Глава торговой сети";
            case 7 -> "Ритейл-магнат";
            case 8 -> "Король рынка";
            case 9 -> "Торговый магнат";
            default -> "Империя торговли";
        };
    }
}