package com.larek.trade.domain;

import com.larek.trade.domain.enums.UpgradeType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "store_upgrade")
@Getter
@Setter
@NoArgsConstructor
public class StoreUpgrade {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private UpgradeType type;

    @Column(name = "level_from", nullable = false)
    private int levelFrom;

    @Column(name = "level_to", nullable = false)
    private int levelTo;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal cost;

    @Column(name = "game_day", nullable = false)
    private int gameDay;

    @Column(name = "applied_at", nullable = false)
    private Instant appliedAt = Instant.now();
}