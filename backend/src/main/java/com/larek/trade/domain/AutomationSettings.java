package com.larek.trade.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "automation_settings")
@Getter
@Setter
@NoArgsConstructor
public class AutomationSettings {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false, unique = true)
    private Store store;

    @Column(nullable = false)
    private boolean enabled = false;

    @Column(name = "budget_limit", nullable = false, precision = 14, scale = 2)
    private BigDecimal budgetLimit = BigDecimal.ZERO;

    @Column(name = "order_multiplier", nullable = false, precision = 6, scale = 3)
    private BigDecimal orderMultiplier = BigDecimal.valueOf(1.5);

    @Column(name = "auto_transfer", nullable = false)
    private boolean autoTransfer = false;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}