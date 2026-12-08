package com.larek.trade.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "demand_history")
@Getter
@Setter
@NoArgsConstructor
public class DemandHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "district_id", nullable = false)
    private District district;

    @Column(name = "game_day", nullable = false)
    private int gameDay;

    @Column(name = "units_sold", nullable = false)
    private int unitsSold = 0;

    @Column(name = "units_missed", nullable = false)
    private int unitsMissed = 0;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal revenue = BigDecimal.ZERO;

    @Column(name = "avg_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal avgPrice = BigDecimal.ZERO;

    @Column(name = "demand_index", nullable = false, precision = 8, scale = 4)
    private BigDecimal demandIndex = BigDecimal.ONE;
}