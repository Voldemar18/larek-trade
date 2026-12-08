package com.larek.trade.domain;

import com.larek.trade.domain.enums.FixtureType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "store_fixture")
@Getter
@Setter
@NoArgsConstructor
public class StoreFixture {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private FixtureType type;

    @Column(name = "slot_index", nullable = false)
    private int slotIndex;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal cost = BigDecimal.ZERO;

    @Column(name = "game_day", nullable = false)
    private int gameDay = 1;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}