package com.larek.trade.domain;

import com.larek.trade.domain.enums.StoreStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "store")
@Getter
@Setter
@NoArgsConstructor
public class Store {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "player_id", nullable = false)
    private Player player;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "district_id", nullable = false)
    private District district;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "building_id", unique = true)
    private CityBuilding building;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false)
    private int level = 1;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private StoreStatus status = StoreStatus.OPEN;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal rent = BigDecimal.ZERO;

    @Column(name = "warehouse_capacity", nullable = false)
    private int warehouseCapacity = 300;

    @Column(nullable = false, precision = 6, scale = 3)
    private BigDecimal attractiveness = BigDecimal.ONE;

    @Column(name = "opening_cost", nullable = false, precision = 14, scale = 2)
    private BigDecimal openingCost = BigDecimal.ZERO;

    @Column(name = "opened_at", nullable = false)
    private Instant openedAt = Instant.now();

    @Column(name = "game_day_opened", nullable = false)
    private int gameDayOpened = 1;

    @Version
    @Column(nullable = false)
    private long version;
}