package com.larek.trade.web;

import com.larek.trade.common.Money;
import com.larek.trade.common.PageResponse;
import com.larek.trade.domain.Player;
import com.larek.trade.domain.enums.TransactionType;
import com.larek.trade.repository.FinancialTransactionRepository;
import com.larek.trade.repository.SaleRepository;
import com.larek.trade.repository.StoreRepository;
import com.larek.trade.service.PlayerService;
import com.larek.trade.service.WarehouseService;
import com.larek.trade.web.dto.FinanceSummaryDto;
import com.larek.trade.web.dto.SalesSummaryDto;
import com.larek.trade.web.dto.TransactionDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@RestController
@RequestMapping("/api")
@Tag(name = "Финансы", description = "Баланс, расходы, журнал операций")
public class FinanceController {

    private final FinancialTransactionRepository transactionRepository;
    private final SaleRepository saleRepository;
    private final StoreRepository storeRepository;
    private final PlayerService playerService;
    private final WarehouseService warehouseService;

    public FinanceController(FinancialTransactionRepository transactionRepository,
                             SaleRepository saleRepository,
                             StoreRepository storeRepository,
                             PlayerService playerService,
                             WarehouseService warehouseService) {
        this.transactionRepository = transactionRepository;
        this.saleRepository = saleRepository;
        this.storeRepository = storeRepository;
        this.playerService = playerService;
        this.warehouseService = warehouseService;
    }

    @GetMapping("/players/{playerId}/transactions")
    @Operation(summary = "Журнал финансовых операций")
    public PageResponse<TransactionDto> transactions(@PathVariable Long playerId,
                                                     @RequestParam(required = false) String type,
                                                     @RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(defaultValue = "30") int size) {
        var pageable = PageRequest.of(page, Math.min(size, 100));
        var result = type == null || type.isBlank()
                ? transactionRepository.findByPlayerIdOrderByOccurredAtDesc(playerId, pageable)
                : transactionRepository.findByPlayerIdAndTypeOrderByOccurredAtDesc(
                        playerId, TransactionType.valueOf(type.toUpperCase()), pageable);
        return PageResponse.of(result, t -> new TransactionDto(t.getId(), t.getType().name(),
                Money.of(t.getAmount()), Money.of(t.getBalanceAfter()), t.getDescription(),
                t.getStore() != null ? t.getStore().getName() : null, t.getGameDay(), t.getOccurredAt()));
    }

    @GetMapping("/players/{playerId}/finance")
    @Operation(summary = "Финансовая сводка игрока")
    public FinanceSummaryDto finance(@PathVariable Long playerId,
                                     @RequestParam(defaultValue = "1") int fromDay) {
        Player player = playerService.requirePlayer(playerId);
        BigDecimal revenue = Money.of(transactionRepository.sumByType(playerId, TransactionType.SALE_REVENUE));
        BigDecimal purchases = Money.of(transactionRepository.sumByType(playerId, TransactionType.PURCHASE_EXPENSE));
        BigDecimal rent = Money.of(transactionRepository.sumByType(playerId, TransactionType.RENT_EXPENSE));
        BigDecimal salaries = Money.of(transactionRepository.sumByType(playerId, TransactionType.SALARY_EXPENSE));
        BigDecimal opening = Money.of(transactionRepository.sumByType(playerId, TransactionType.STORE_OPENING));
        BigDecimal upgrades = Money.of(transactionRepository.sumByType(playerId, TransactionType.UPGRADE_EXPENSE));
        BigDecimal withdrawals = Money.of(transactionRepository.sumByType(playerId, TransactionType.WITHDRAWAL));
        BigDecimal delivery = Money.of(transactionRepository.sumByType(playerId, TransactionType.DELIVERY_FEE));

        BigDecimal expenses = purchases.add(rent).add(salaries).add(opening).add(upgrades)
                .add(withdrawals).add(delivery);
        BigDecimal netProfit = revenue.add(expenses);

        BigDecimal inventoryValue = BigDecimal.ZERO;
        for (var store : storeRepository.findByPlayerIdOrderByIdAsc(playerId)) {
            inventoryValue = inventoryValue.add(warehouseService.stockValue(store.getId()));
        }

        List<SalesSummaryDto.DailyPointDto> daily = buildDaily(playerId, fromDay, player.getGameDay());

        return new FinanceSummaryDto(Money.of(player.getBalance()), revenue, purchases, rent, salaries,
                opening, upgrades, withdrawals, Money.of(expenses), Money.of(netProfit),
                Money.of(inventoryValue), player.getGameDay(), daily);
    }

    private List<SalesSummaryDto.DailyPointDto> buildDaily(Long playerId, int fromDay, int toDay) {
        Map<Integer, BigDecimal[]> byDay = new TreeMap<>();
        for (var store : storeRepository.findByPlayerIdOrderByIdAsc(playerId)) {
            for (var row : saleRepository.aggregateByDay(store.getId(), fromDay, toDay)) {
                BigDecimal[] acc = byDay.computeIfAbsent(row.getDay(),
                        d -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
                acc[0] = acc[0].add(row.getRevenue() == null ? BigDecimal.ZERO : row.getRevenue());
                acc[1] = acc[1].add(row.getCost() == null ? BigDecimal.ZERO : row.getCost());
                acc[2] = acc[2].add(row.getProfit() == null ? BigDecimal.ZERO : row.getProfit());
            }
        }
        List<SalesSummaryDto.DailyPointDto> daily = new ArrayList<>();
        byDay.forEach((day, acc) -> daily.add(new SalesSummaryDto.DailyPointDto(day,
                Money.of(acc[0]), Money.of(acc[1]), Money.of(acc[2]), 0)));
        return daily;
    }
}