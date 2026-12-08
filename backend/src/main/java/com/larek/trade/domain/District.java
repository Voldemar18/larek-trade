package com.larek.trade.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

@Entity
@Table(name = "district")
@Getter
@Setter
@NoArgsConstructor
public class District {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 32)
    private String code;

    @Column(nullable = false, length = 80)
    private String name;

    @Column(length = 400)
    private String description;

    @Column(name = "min_x", nullable = false, precision = 10, scale = 2)
    private BigDecimal minX;

    @Column(name = "max_x", nullable = false, precision = 10, scale = 2)
    private BigDecimal maxX;

    @Column(name = "min_z", nullable = false, precision = 10, scale = 2)
    private BigDecimal minZ;

    @Column(name = "max_z", nullable = false, precision = 10, scale = 2)
    private BigDecimal maxZ;

    @Column(name = "wealth_index", nullable = false, precision = 6, scale = 3)
    private BigDecimal wealthIndex = BigDecimal.ONE;

    @Column(name = "foot_traffic", nullable = false, precision = 8, scale = 3)
    private BigDecimal footTraffic = BigDecimal.valueOf(100);

    @Column(name = "rent_multiplier", nullable = false, precision = 6, scale = 3)
    private BigDecimal rentMultiplier = BigDecimal.ONE;

    @Column(name = "opening_cost_multiplier", nullable = false, precision = 6, scale = 3)
    private BigDecimal openingCostMultiplier = BigDecimal.ONE;

    @Column(name = "price_sensitivity", nullable = false, precision = 6, scale = 3)
    private BigDecimal priceSensitivity = BigDecimal.ONE;

    @Column(name = "preference_profile", nullable = false, length = 120)
    private String preferenceProfile = "FOOD,DRINKS";

    @Column(name = "color_hex", nullable = false, length = 9)
    private String colorHex = "#7aa2f7";

    public List<String> preferredCategories() {
        return Arrays.stream(preferenceProfile.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    public double preferenceWeight(String categoryCode) {
        List<String> preferred = preferredCategories();
        int index = preferred.indexOf(categoryCode);
        if (index < 0) {
            return 0.55;
        }
        return switch (index) {
            case 0 -> 1.35;
            case 1 -> 1.15;
            default -> 1.00;
        };
    }
}