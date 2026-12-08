package com.larek.trade.service;

import com.larek.trade.config.GameProperties;
import com.larek.trade.domain.CityBuilding;
import com.larek.trade.domain.District;
import com.larek.trade.domain.Supplier;
import com.larek.trade.domain.enums.BuildingType;
import com.larek.trade.repository.CityBuildingRepository;
import com.larek.trade.repository.DistrictRepository;
import com.larek.trade.repository.StoreRepository;
import com.larek.trade.repository.SupplierRepository;
import com.larek.trade.web.dto.BuildingDto;
import com.larek.trade.web.dto.CityLayoutDto;
import com.larek.trade.web.dto.DistrictDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

/**
 * Город: детерминированная генерация кварталов и выдача раскладки для 3D-клиента.
 *
 * Раскладка строится по сетке: 4 квартала в каждом направлении, дороги между ними.
 * Кварталы разбиты на 4 участка, каждый участок - здание. Часть зданий помечена
 * как бизнес-слоты: только на них можно открыть магазин.
 */
@Service
@Transactional
public class CityService {

    private static final Logger log = LoggerFactory.getLogger(CityService.class);

    public static final int CITY_SIZE = 240;
    public static final int ROAD_WIDTH = 16;
    public static final int BLOCK_SPACING = 64;
    public static final double SIDEWALK_WIDTH = 4.0;
    public static final double[] BLOCK_CENTERS = {-96, -32, 32, 96};
    public static final double[] ROAD_LINES = {-64, 0, 64};
    private static final double PLOT_OFFSET = 11.0;

    private static final String[] OLDTOWN_NAMES = {
            "Дом купца Сытина", "Пекарня на Заводской", "Лавка «Всё для дома»", "Мастерская",
            "Дом с мезонином", "Склад старой мельницы", "Аптека", "Чайная"
    };
    private static final String[] MARKET_NAMES = {
            "Торговые ряды", "Мясные лавки", "Молочная ферма", "Рыбный павильон",
            "Пряничный павильон", "Овощные ряды", "Торговый центр «Центральный»", "Фруктовая лавка"
    };
    private static final String[] PARK_NAMES = {
            "Жилой дом на Липовой", "Детская площадка", "Парковка", "Спортзал",
            "Дом у пруда", "Кофейня в парке", "Мини-маркет", "Дом на Берёзовой"
    };
    private static final String[] BUSINESS_NAMES = {
            "Бизнес-центр «Меркурий»", "Офисный центр «Гранит»", "Торговый комплекс «Плаза»", "Банк",
            "Деловой дом", "Коворкинг", "Гостиница", "Офис «Прогресс»"
    };

    private final DistrictRepository districtRepository;
    private final CityBuildingRepository buildingRepository;
    private final StoreRepository storeRepository;
    private final SupplierRepository supplierRepository;
    private final GameProperties properties;

    public CityService(DistrictRepository districtRepository,
                       CityBuildingRepository buildingRepository,
                       StoreRepository storeRepository,
                       SupplierRepository supplierRepository,
                       GameProperties properties) {
        this.districtRepository = districtRepository;
        this.buildingRepository = buildingRepository;
        this.storeRepository = storeRepository;
        this.supplierRepository = supplierRepository;
        this.properties = properties;
    }

    /**
     * Генерирует город, если он ещё не создан. Метод идемпотентен.
     */
    public void ensureCityGenerated() {
        if (buildingRepository.count() > 0) {
            return;
        }
        List<District> districts = districtRepository.findAllByOrderByIdAsc();
        if (districts.isEmpty()) {
            log.warn("Районы не найдены, город не будет сгенерирован");
            return;
        }
        Random random = new Random(properties.getCity().getSeed());
        List<CityBuilding> buildings = new ArrayList<>();

        Map<String, District> byCode = new HashMap<>();
        districts.forEach(d -> byCode.put(d.getCode(), d));

        int blockIndex = 0;
        for (double cx : BLOCK_CENTERS) {
            for (double cz : BLOCK_CENTERS) {
                District district = resolveDistrictInternal(cx, cz, districts);
                if (district == null) {
                    continue;
                }
                generateBlock(buildings, district, cx, cz, blockIndex, random);
                blockIndex++;
            }
        }

        // Склады и базы поставщиков размещаются в свободных местах района,
        // чтобы не пересекаться с жилыми и торговыми кварталами.
        for (District district : districts) {
            double[] spot = findFreeSpot(district, buildings, 22, 16);
            if (spot != null) {
                buildings.add(building(district, BuildingType.WAREHOUSE, "Городской склад",
                        spot[0], spot[1], 22, 16, 12, "#8d99ae"));
            }
        }
        for (Supplier supplier : supplierRepository.findAllByOrderByIdAsc()) {
            District district = supplier.getDistrict() != null ? supplier.getDistrict() : districts.get(0);
            double[] spot = findFreeSpot(district, buildings, 20, 18);
            if (spot == null) {
                continue;
            }
            CityBuilding depot = building(district, BuildingType.SUPPLIER_DEPOT, "База «" + supplier.getName() + "»",
                    spot[0], spot[1], 20, 18, 10, "#b5838d");
            depot.setSupplier(supplier);
            buildings.add(depot);
        }

        buildingRepository.saveAll(buildings);
        log.info("Город сгенерирован: {} объектов", buildings.size());
    }

    private void generateBlock(List<CityBuilding> buildings, District district, double cx, double cz,
                               int blockIndex, Random random) {
        String[] names = switch (district.getCode()) {
            case "OLDTOWN" -> OLDTOWN_NAMES;
            case "MARKET" -> MARKET_NAMES;
            case "PARK" -> PARK_NAMES;
            default -> BUSINESS_NAMES;
        };
        int plot = 0;
        for (int dx = -1; dx <= 1; dx += 2) {
            for (int dz = -1; dz <= 1; dz += 2) {
                double x = cx + dx * PLOT_OFFSET;
                double z = cz + dz * PLOT_OFFSET;
                int index = (blockIndex * 4 + plot) % names.length;
                BuildingType type = pickType(district, blockIndex, plot, random);
                double w = 10 + random.nextDouble() * 7;
                double d = 10 + random.nextDouble() * 7;
                double h = heightFor(type, district, random);
                String color = colorFor(type, district, random);
                CityBuilding b = building(district, type, names[index], x, z, w, d, h, color);
                if (type == BuildingType.BUSINESS_SLOT) {
                    b.setBusinessSlot(true);
                    b.setSlotPrice(BigDecimal.valueOf(GameConstants.BASE_OPENING_COST.doubleValue()
                            * district.getOpeningCostMultiplier().doubleValue())
                            .setScale(2, RoundingMode.HALF_UP));
                    b.setName("Помещение под магазин");
                }
                if (type == BuildingType.PARK || type == BuildingType.PARKING) {
                    b.setInteractive(false);
                }
                buildings.add(b);
                plot++;
            }
        }
    }

    private BuildingType pickType(District district, int blockIndex, int plot, Random random) {
        boolean slot = plot == 0 || (blockIndex % 3 == 0 && plot == 3);
        if (slot) {
            return BuildingType.BUSINESS_SLOT;
        }
        return switch (district.getCode()) {
            case "OLDTOWN" -> switch (random.nextInt(10)) {
                case 0, 1, 2, 3, 4 -> BuildingType.RESIDENTIAL;
                case 5, 6 -> BuildingType.SHOP;
                case 7 -> BuildingType.KIOSK;
                case 8 -> BuildingType.WAREHOUSE;
                default -> BuildingType.PARKING;
            };
            case "MARKET" -> switch (random.nextInt(10)) {
                case 0, 1 -> BuildingType.RESIDENTIAL;
                case 2, 3, 4, 5 -> BuildingType.SHOP;
                case 6, 7 -> BuildingType.MALL;
                case 8 -> BuildingType.WAREHOUSE;
                default -> BuildingType.PARKING;
            };
            case "PARK" -> switch (random.nextInt(10)) {
                case 0, 1, 2, 3, 4 -> BuildingType.RESIDENTIAL;
                case 5 -> BuildingType.PARK;
                case 6, 7 -> BuildingType.PARKING;
                case 8 -> BuildingType.SHOP;
                default -> BuildingType.KIOSK;
            };
            default -> switch (random.nextInt(10)) {
                case 0, 1, 2, 3 -> BuildingType.OFFICE;
                case 4, 5 -> BuildingType.MALL;
                case 6 -> BuildingType.SHOP;
                case 7 -> BuildingType.RESIDENTIAL;
                case 8 -> BuildingType.PARKING;
                default -> BuildingType.OFFICE;
            };
        };
    }

    private double heightFor(BuildingType type, District district, Random random) {
        return switch (type) {
            case RESIDENTIAL -> 10 + random.nextDouble() * 8;
            case OFFICE -> 22 + random.nextDouble() * 26;
            case MALL -> 9 + random.nextDouble() * 5;
            case SHOP -> 6 + random.nextDouble() * 3;
            case KIOSK -> 3.5 + random.nextDouble();
            case WAREHOUSE -> 7 + random.nextDouble() * 4;
            case SUPPLIER_DEPOT -> 8 + random.nextDouble() * 3;
            case BUSINESS_SLOT -> 5 + random.nextDouble() * 2;
            case PARK -> 0.6;
            case PARKING -> 0.4;
        };
    }

    private String colorFor(BuildingType type, District district, Random random) {
        return switch (type) {
            case RESIDENTIAL -> district.getCode().equals("OLDTOWN") ? "#c98b6b" : "#b9b2a4";
            case OFFICE -> "#7f97b5";
            case MALL -> "#a9875f";
            case SHOP -> "#c2a15f";
            case KIOSK -> "#d4a373";
            case WAREHOUSE -> "#8d99ae";
            case SUPPLIER_DEPOT -> "#b5838d";
            case BUSINESS_SLOT -> "#66d9a3";
            case PARK -> "#6fbf73";
            case PARKING -> "#5c5f66";
        };
    }

    private CityBuilding building(District district, BuildingType type, String name,
                                  double x, double z, double w, double d, double h, String color) {
        CityBuilding b = new CityBuilding();
        b.setDistrict(district);
        b.setType(type);
        b.setName(name);
        b.setX(BigDecimal.valueOf(x).setScale(2, RoundingMode.HALF_UP));
        b.setZ(BigDecimal.valueOf(z).setScale(2, RoundingMode.HALF_UP));
        b.setWidth(BigDecimal.valueOf(w).setScale(2, RoundingMode.HALF_UP));
        b.setDepth(BigDecimal.valueOf(d).setScale(2, RoundingMode.HALF_UP));
        b.setHeight(BigDecimal.valueOf(h).setScale(2, RoundingMode.HALF_UP));
        b.setRotation(BigDecimal.ZERO);
        b.setColor(color);
        b.setInteractive(type == BuildingType.SHOP || type == BuildingType.KIOSK
                || type == BuildingType.MALL || type == BuildingType.WAREHOUSE
                || type == BuildingType.SUPPLIER_DEPOT || type == BuildingType.BUSINESS_SLOT);
        return b;
    }

    private District resolveDistrictInternal(double x, double z, List<District> districts) {
        for (District d : districts) {
            if (x >= d.getMinX().doubleValue() && x <= d.getMaxX().doubleValue()
                    && z >= d.getMinZ().doubleValue() && z <= d.getMaxZ().doubleValue()) {
                return d;
            }
        }
        return districts.get(0);
    }

    @Transactional(readOnly = true)
    public Optional<District> resolveDistrict(double x, double z) {
        return districtRepository.findAllByOrderByIdAsc().stream()
                .filter(d -> x >= d.getMinX().doubleValue() && x <= d.getMaxX().doubleValue()
                        && z >= d.getMinZ().doubleValue() && z <= d.getMaxZ().doubleValue())
                .findFirst();
    }

    @Transactional
    public CityLayoutDto getLayout(Long playerId) {
        ensureCityGenerated();
        List<District> districts = districtRepository.findAllByOrderByIdAsc();
        List<CityBuilding> buildings = buildingRepository.findAllByOrderByIdAsc();

        Map<Long, String> storeNames = new HashMap<>();
        Map<Long, Long> buildingStores = new HashMap<>();
        if (playerId != null) {
            storeRepository.findByPlayerIdOrderByIdAsc(playerId).forEach(s -> {
                if (s.getBuilding() != null) {
                    storeNames.put(s.getBuilding().getId(), s.getName());
                    buildingStores.put(s.getBuilding().getId(), s.getId());
                }
            });
        }

        Map<String, Long> ownedByDistrict = new HashMap<>();
        Map<String, Integer> slotsByDistrict = new HashMap<>();
        if (playerId != null) {
            storeRepository.findByPlayerIdOrderByIdAsc(playerId)
                    .forEach(s -> ownedByDistrict.merge(s.getDistrict().getCode(), 1L, Long::sum));
        }
        for (CityBuilding b : buildings) {
            if (b.isBusinessSlot() && !buildingStores.containsKey(b.getId())) {
                slotsByDistrict.merge(b.getDistrict().getCode(), 1, Integer::sum);
            }
        }

        List<DistrictDto> districtDtos = districts.stream()
                .map(d -> toDto(d, ownedByDistrict.getOrDefault(d.getCode(), 0L),
                        slotsByDistrict.getOrDefault(d.getCode(), 0)))
                .toList();

        List<BuildingDto> buildingDtos = buildings.stream()
                .map(b -> toDto(b, buildingStores.get(b.getId()), storeNames.get(b.getId())))
                .toList();

        District spawnDistrict = districts.stream()
                .filter(d -> d.getCode().equals("OLDTOWN"))
                .findFirst()
                .orElse(districts.get(0));

        // Точка появления — на перекрёстке ближайшем к центру стартового района,
        // чтобы игрок не оказался внутри здания.
        double spawnX = nearestRoad((spawnDistrict.getMinX().doubleValue() + spawnDistrict.getMaxX().doubleValue()) / 2);
        double spawnZ = nearestRoad((spawnDistrict.getMinZ().doubleValue() + spawnDistrict.getMaxZ().doubleValue()) / 2);
        CityLayoutDto.CityConfigDto config = new CityLayoutDto.CityConfigDto(
                CITY_SIZE, ROAD_WIDTH, BLOCK_SPACING, SIDEWALK_WIDTH, spawnX, spawnZ);

        return new CityLayoutDto(districtDtos, buildingDtos, config);
    }

    /** Ближайшая координата дороги — используется для точки появления игрока. */
    public static double nearestRoad(double value) {
        double best = ROAD_LINES[0];
        for (double line : ROAD_LINES) {
            if (Math.abs(line - value) < Math.abs(best - value)) {
                best = line;
            }
        }
        return best;
    }

    /**
     * Поиск свободного места в районе под здание заданного размера.
     * Перебирает сетку точек и проверяет пересечение с уже размещёнными зданиями,
     * дорогами и границами района.
     */
    private double[] findFreeSpot(District district, List<CityBuilding> buildings, double width, double depth) {
        double minX = district.getMinX().doubleValue();
        double maxX = district.getMaxX().doubleValue();
        double minZ = district.getMinZ().doubleValue();
        double maxZ = district.getMaxZ().doubleValue();
        double step = 8;
        for (double z = maxZ - 14; z > minZ + 10; z -= step) {
            for (double x = minX + 14; x < maxX - 10; x += step) {
                if (!isFree(x, z, width, depth, buildings)) {
                    continue;
                }
                return new double[]{x, z};
            }
        }
        return null;
    }

    private boolean isFree(double x, double z, double width, double depth, List<CityBuilding> buildings) {
        for (double road : ROAD_LINES) {
            if (Math.abs(x - road) < ROAD_WIDTH / 2 + width / 2 + SIDEWALK_WIDTH
                    || Math.abs(z - road) < ROAD_WIDTH / 2 + depth / 2 + SIDEWALK_WIDTH) {
                return false;
            }
        }
        for (CityBuilding other : buildings) {
            double otherX = other.getX().doubleValue();
            double otherZ = other.getZ().doubleValue();
            double otherW = other.getWidth().doubleValue();
            double otherD = other.getDepth().doubleValue();
            boolean overlapX = Math.abs(x - otherX) < (width + otherW) / 2 + 2;
            boolean overlapZ = Math.abs(z - otherZ) < (depth + otherD) / 2 + 2;
            if (overlapX && overlapZ) {
                return false;
            }
        }
        return true;
    }

    private DistrictDto toDto(District d, long owned, int slots) {
        BigDecimal baseOpening = GameConstants.BASE_OPENING_COST
                .multiply(d.getOpeningCostMultiplier())
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal baseRent = GameConstants.BASE_DAILY_RENT
                .multiply(d.getRentMultiplier())
                .setScale(2, RoundingMode.HALF_UP);
        return new DistrictDto(d.getId(), d.getCode(), d.getName(), d.getDescription(),
                d.getMinX().doubleValue(), d.getMaxX().doubleValue(),
                d.getMinZ().doubleValue(), d.getMaxZ().doubleValue(),
                d.getWealthIndex(), d.getFootTraffic(), d.getRentMultiplier(),
                d.getOpeningCostMultiplier(), d.getPriceSensitivity(),
                d.preferredCategories(), d.getColorHex(), baseOpening, baseRent, owned, slots);
    }

    private BuildingDto toDto(CityBuilding b, Long storeId, String storeName) {
        return new BuildingDto(b.getId(), b.getType().name(), b.getName(),
                b.getX().doubleValue(), b.getZ().doubleValue(),
                b.getWidth().doubleValue(), b.getDepth().doubleValue(), b.getHeight().doubleValue(),
                b.getRotation().doubleValue(), b.getColor(), b.isInteractive(),
                b.getDistrict().getId(), b.getDistrict().getCode(),
                b.getSupplier() != null ? b.getSupplier().getId() : null,
                b.getSupplier() != null ? b.getSupplier().getName() : null,
                b.isBusinessSlot(), b.getSlotPrice(), storeId, storeName);
    }

    @Transactional(readOnly = true)
    public List<CityBuilding> availableSlots(String districtCode) {
        return buildingRepository.findAllByOrderByIdAsc().stream()
                .filter(CityBuilding::isBusinessSlot)
                .filter(b -> districtCode == null || b.getDistrict().getCode().equals(districtCode))
                .filter(b -> !storeRepository.existsByBuildingId(b.getId()))
                .sorted(Comparator.comparing(b -> b.getSlotPrice() == null ? BigDecimal.ZERO : b.getSlotPrice()))
                .toList();
    }
}