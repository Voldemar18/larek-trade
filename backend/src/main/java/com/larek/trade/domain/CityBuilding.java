package com.larek.trade.domain;

import com.larek.trade.domain.enums.BuildingType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "city_building")
@Getter
@Setter
@NoArgsConstructor
public class CityBuilding {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "district_id", nullable = false)
    private District district;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private BuildingType type;

    @Column(length = 120)
    private String name;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal x;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal z;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal width;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal depth;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal height;

    @Column(nullable = false, precision = 10, scale = 4)
    private BigDecimal rotation = BigDecimal.ZERO;

    @Column(length = 9)
    private String color;

    @Column(nullable = false)
    private boolean interactive = false;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "supplier_id")
    private Supplier supplier;

    @Column(name = "business_slot", nullable = false)
    private boolean businessSlot = false;

    @Column(name = "slot_price", precision = 14, scale = 2)
    private BigDecimal slotPrice;
}