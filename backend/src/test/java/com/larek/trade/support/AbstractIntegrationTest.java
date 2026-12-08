package com.larek.trade.support;

import com.larek.trade.domain.Player;
import com.larek.trade.repository.CityBuildingRepository;
import com.larek.trade.repository.DistrictRepository;
import com.larek.trade.repository.PlayerRepository;
import com.larek.trade.repository.ProductRepository;
import com.larek.trade.repository.StoreRepository;
import com.larek.trade.repository.SupplierRepository;
import com.larek.trade.service.CityService;
import com.larek.trade.service.PlayerService;
import com.larek.trade.web.dto.CreatePlayerRequest;
import com.larek.trade.web.dto.GameStateDto;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;

/**
 * Базовый класс интеграционных тестов.
 *
 * Тесты работают с отдельной базой PostgreSQL 17 (профиль test, БД larek_test).
 * Каждый тест создаёт собственного игрока, поэтому тесты независимы друг от друга.
 */
@SpringBootTest
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

    @Autowired
    protected ApplicationContext applicationContext;

    @Autowired
    protected PlayerService playerService;

    @Autowired
    protected PlayerRepository playerRepository;

    @Autowired
    protected StoreRepository storeRepository;

    @Autowired
    protected ProductRepository productRepository;

    @Autowired
    protected SupplierRepository supplierRepository;

    @Autowired
    protected DistrictRepository districtRepository;

    @Autowired
    protected CityBuildingRepository buildingRepository;

    @Autowired
    protected CityService cityService;

    protected Player player;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    /**
     * Очистка данных игроков перед каждым тестом. Справочники (районы, товары,
     * поставщики, здания) сохраняются, поэтому бизнес-слоты освобождаются
     * и тесты не влияют друг на друга.
     */
    @BeforeEach
    void cleanPlayerData() {
        jdbcTemplate.execute("""
                TRUNCATE TABLE notification, financial_transaction, sale_item, sale,
                               supply_item, supply, warehouse_item, warehouse,
                               store_product, automation_settings, store_upgrade,
                               demand_history, customer_activity, store_fixture, store, game_progress, player
                RESTART IDENTITY CASCADE
                """);
    }

    @BeforeEach
    void createPlayer() {
        cityService.ensureCityGenerated();
        String name = "test-" + System.nanoTime();
        GameStateDto state = playerService.createPlayer(new CreatePlayerRequest(name));
        player = playerRepository.findById(state.player().id()).orElseThrow();
    }
}
