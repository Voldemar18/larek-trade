package com.larek.trade.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "game_progress")
@Getter
@Setter
@NoArgsConstructor
public class GameProgress {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "player_id", nullable = false, unique = true)
    private Player player;

    @Column(nullable = false)
    private int level = 1;

    @Column(nullable = false)
    private int experience = 0;

    @Column(name = "total_revenue", nullable = false, precision = 16, scale = 2)
    private BigDecimal totalRevenue = BigDecimal.ZERO;

    @Column(name = "total_profit", nullable = false, precision = 16, scale = 2)
    private BigDecimal totalProfit = BigDecimal.ZERO;

    @Column(name = "total_sales_count", nullable = false)
    private int totalSalesCount = 0;

    @Column(name = "stores_opened", nullable = false)
    private int storesOpened = 0;

    @Column(name = "upgrades_bought", nullable = false)
    private int upgradesBought = 0;

    @Column(name = "unlocked_features", nullable = false, length = 255)
    private String unlockedFeatures = "BASIC";

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}