package com.larek.trade.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "player")
@Getter
@Setter
@NoArgsConstructor
public class Player {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 64)
    private String name;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal balance = BigDecimal.ZERO;

    @Column(nullable = false)
    private int level = 1;

    @Column(nullable = false)
    private int experience = 0;

    @Column(name = "game_day", nullable = false)
    private int gameDay = 1;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "current_district_id")
    private District currentDistrict;

    @Column(name = "position_x", nullable = false, precision = 10, scale = 2)
    private BigDecimal positionX = BigDecimal.ZERO;

    @Column(name = "position_y", nullable = false, precision = 10, scale = 2)
    private BigDecimal positionY = BigDecimal.ZERO;

    @Column(name = "position_z", nullable = false, precision = 10, scale = 2)
    private BigDecimal positionZ = BigDecimal.ZERO;

    @Column(name = "camera_yaw", nullable = false, precision = 10, scale = 4)
    private BigDecimal cameraYaw = BigDecimal.ZERO;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "inside_store_id")
    private Store insideStore;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "last_played_at", nullable = false)
    private Instant lastPlayedAt = Instant.now();

    @Version
    @Column(nullable = false)
    private long version;
}