-- =====================================================================
--  Базовый контент игры: районы, категории, товары, поставщики, каталог
-- =====================================================================

INSERT INTO district (code, name, description, min_x, max_x, min_z, max_z,
                      wealth_index, foot_traffic, rent_multiplier, opening_cost_multiplier,
                      price_sensitivity, preference_profile, color_hex) VALUES
('OLDTOWN', 'Старый город', 'Тесные улочки с исторической застройкой. Аренда дешёвая, покупатели неприхотливы, но и кошелёк у них небогатый.',
 -120, 0, -120, 0, 0.850, 110.000, 0.700, 0.700, 1.250, 'FOOD,DRINKS,HOUSEHOLD', '#d98a5f'),
('MARKET', 'Центральный рынок', 'Самое людное место города. Проходимость огромная, конкуренция тоже.',
 0, 120, -120, 0, 1.000, 195.000, 1.200, 1.100, 1.150, 'FOOD,DRINKS,CLOTHING', '#e0b64a'),
('PARK', 'Парковый район', 'Спокойный спальный район с семьями и детскими площадками. Любят товары для дома.',
 -120, 0, 0, 120, 1.050, 95.000, 0.850, 0.800, 0.950, 'HOUSEHOLD,FOOD,ELECTRONICS', '#6fbf73'),
('BUSINESS', 'Деловой центр', 'Стеклянные офисы и состоятельные покупатели. Самая дорогая аренда и самые большие чеки.',
 0, 120, 0, 120, 1.450, 150.000, 1.900, 1.800, 0.750, 'ELECTRONICS,CLOTHING,DRINKS', '#5f8fd9');

INSERT INTO product_category (code, name, base_demand, icon) VALUES
('FOOD', 'Продукты', 1.200, 'bread'),
('DRINKS', 'Напитки', 1.150, 'cup'),
('HOUSEHOLD', 'Хозтовары', 0.850, 'spray'),
('ELECTRONICS', 'Электроника', 0.650, 'chip'),
('CLOTHING', 'Одежда', 0.700, 'shirt');

INSERT INTO product (sku, name, category_id, unit, purchase_price, retail_price, base_demand, price_elasticity)
SELECT v.sku, v.name, c.id, v.unit, v.purchase, v.retail, v.demand, v.elasticity
FROM (VALUES
    ('FOOD-BREAD',      'Хлеб «Румяный»',            'FOOD',        'шт',    18.00,   32.00, 1.400, 1.40),
    ('FOOD-MILK',       'Молоко 1 л',                'FOOD',        'шт',    42.00,   68.00, 1.300, 1.50),
    ('FOOD-CHEESE',     'Сыр «Российский» 100 г',    'FOOD',        'шт',    95.00,  165.00, 0.700, 1.70),
    ('FOOD-SAUSAGE',    'Колбаса «Докторская» 300 г','FOOD',        'шт',   180.00,  290.00, 0.800, 1.60),
    ('FOOD-APPLE',      'Яблоки, 1 кг',              'FOOD',        'кг',    55.00,   99.00, 0.900, 1.40),
    ('FOOD-CHOCO',      'Шоколад «Алёнка»',          'FOOD',        'шт',    60.00,  105.00, 0.850, 1.50),
    ('FOOD-COOKIE',     'Печенье овсяное',           'FOOD',        'шт',    35.00,   69.00, 0.700, 1.60),
    ('FOOD-CHIPS',      'Чипсы картофельные',        'FOOD',        'шт',    45.00,   89.00, 0.950, 1.90),
    ('DRINK-WATER',     'Вода питьевая 0,5 л',       'DRINKS',      'шт',    12.00,   29.00, 1.500, 2.00),
    ('DRINK-COLA',      'Кола 0,5 л',                'DRINKS',      'шт',    38.00,   79.00, 1.400, 2.10),
    ('DRINK-JUICE',     'Сок яблочный 1 л',          'DRINKS',      'шт',    55.00,   99.00, 0.900, 1.60),
    ('DRINK-COFFEE',    'Кофе растворимый 100 г',    'DRINKS',      'шт',   190.00,  329.00, 0.600, 1.80),
    ('DRINK-TEA',       'Чай чёрный, 25 пакетиков',  'DRINKS',      'шт',    85.00,  149.00, 0.700, 1.60),
    ('DRINK-ENERGY',    'Энергетик 0,45 л',          'DRINKS',      'шт',    55.00,  119.00, 0.800, 2.20),
    ('HOME-SOAP',       'Мыло туалетное',            'HOUSEHOLD',   'шт',    22.00,   45.00, 0.700, 1.40),
    ('HOME-POWDER',     'Стиральный порошок 3 кг',   'HOUSEHOLD',   'шт',   320.00,  499.00, 0.450, 1.50),
    ('HOME-TOWELS',     'Бумажные полотенца',        'HOUSEHOLD',   'шт',    65.00,  129.00, 0.600, 1.50),
    ('HOME-BULB',       'Лампа LED 9 Вт',            'HOUSEHOLD',   'шт',    95.00,  189.00, 0.500, 1.60),
    ('HOME-DISH',       'Средство для посуды',       'HOUSEHOLD',   'шт',    88.00,  159.00, 0.550, 1.50),
    ('TECH-EARBUDS',    'Наушники TWS',              'ELECTRONICS', 'шт',   950.00, 1690.00, 0.300, 1.90),
    ('TECH-POWERBANK',  'Внешний аккумулятор 10000', 'ELECTRONICS', 'шт',   690.00, 1290.00, 0.350, 1.80),
    ('TECH-CABLE',      'Кабель USB-C',              'ELECTRONICS', 'шт',   120.00,  290.00, 0.600, 1.70),
    ('TECH-FLASH',      'Флешка 64 ГБ',              'ELECTRONICS', 'шт',   340.00,  649.00, 0.400, 1.70),
    ('CLOTH-SOCKS',     'Носки х/б, 3 пары',         'CLOTHING',    'уп',    90.00,  179.00, 0.500, 1.60),
    ('CLOTH-TSHIRT',    'Футболка базовая',          'CLOTHING',    'шт',   240.00,  499.00, 0.350, 1.70),
    ('CLOTH-CAP',       'Кепка',                     'CLOTHING',    'шт',   180.00,  399.00, 0.300, 1.80)
) AS v(sku, name, cat, unit, purchase, retail, demand, elasticity)
JOIN product_category c ON c.code = v.cat;

INSERT INTO supplier (code, name, description, district_id, markup, delivery_fee, min_order_value, lead_time_hours, reliability)
SELECT v.code, v.name, v.description, d.id, v.markup, v.fee, v.min_order, v.lead, v.reliability
FROM (VALUES
    ('OPTTORG', 'ОптТорг-Центр',  'Крупный оптовик рядом с рынком. Широкий ассортимент продуктов и напитков.',
     'MARKET',  1.000, 250.00, 1500.00, 12, 0.960),
    ('FRESHPUT', 'Свежий Путь',   'Небольшая фермерская база. Дешевле, но привозит не всё и иногда опаздывает.',
     'OLDTOWN', 0.960, 180.00, 1000.00,  8, 0.920),
    ('TECHNOSNAB', 'ТехноСнаб',   'Поставщик электроники для делового центра. Дорогая доставка, но высокие чеки.',
     'BUSINESS', 1.050, 400.00, 3000.00, 24, 0.980),
    ('DOMBYT',   'Дом&Быт',       'Хозтовары и одежда. Гибкие условия для небольших точек.',
     'PARK',    0.980, 150.00,  800.00, 10, 0.950)
) AS v(code, name, description, district, markup, fee, min_order, lead, reliability)
JOIN district d ON d.code = v.district;

-- Каталог предложений: цена поставщика = базовая закупочная цена * наценка поставщика
INSERT INTO supplier_offer (supplier_id, product_id, unit_price, min_quantity, available)
SELECT s.id, p.id, ROUND(p.purchase_price * s.markup, 2), 1, TRUE
FROM supplier s
JOIN product p ON (
        (s.code = 'OPTTORG'    AND p.category_id IN (SELECT id FROM product_category WHERE code IN ('FOOD', 'DRINKS')))
     OR (s.code = 'FRESHPUT'   AND p.category_id IN (SELECT id FROM product_category WHERE code = 'FOOD'))
     OR (s.code = 'TECHNOSNAB' AND p.category_id IN (SELECT id FROM product_category WHERE code IN ('ELECTRONICS', 'CLOTHING')))
     OR (s.code = 'DOMBYT'     AND p.category_id IN (SELECT id FROM product_category WHERE code IN ('HOUSEHOLD', 'CLOTHING')))
);

-- Стартовая точка «ларёк» в Старом городе: создаётся генератором города,
-- поэтому здесь только фиксируем базовые экономические параметры.
INSERT INTO product_category (code, name, base_demand, icon) VALUES ('MISC', 'Разное', 0.500, 'box');
