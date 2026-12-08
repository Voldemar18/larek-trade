package com.larek.trade.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "customer_activity")
@Getter
@Setter
@NoArgsConstructor
public class CustomerActivity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "district_id", nullable = false)
    private District district;

    @Column(name = "game_day", nullable = false)
    private int gameDay;

    @Column(nullable = false)
    private int visitors = 0;

    @Column(nullable = false)
    private int buyers = 0;

    @Column(nullable = false, precision = 6, scale = 4)
    private BigDecimal conversion = BigDecimal.ZERO;
}