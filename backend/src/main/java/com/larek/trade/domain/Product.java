package com.larek.trade.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "product")
@Getter
@Setter
@NoArgsConstructor
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 32)
    private String sku;

    @Column(nullable = false, length = 120)
    private String name;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private ProductCategory category;

    @Column(nullable = false, length = 16)
    private String unit = "шт";

    @Column(name = "purchase_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal purchasePrice;

    @Column(name = "retail_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal retailPrice;

    @Column(name = "base_demand", nullable = false, precision = 6, scale = 3)
    private BigDecimal baseDemand = BigDecimal.ONE;

    @Column(name = "price_elasticity", nullable = false, precision = 6, scale = 3)
    private BigDecimal priceElasticity = BigDecimal.valueOf(1.5);

    @Column(nullable = false)
    private boolean active = true;

    public double referencePrice() {
        return retailPrice.doubleValue();
    }
}