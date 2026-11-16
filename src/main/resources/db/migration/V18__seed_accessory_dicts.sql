-- Миграция 18: стартовые справочники аксессуаров.
-- Названия можно поменять/дополнить позже через справочники в интерфейсе.

INSERT INTO accessory_types (name, is_archived) VALUES
                                                    ('Платок', false),
                                                    ('Мешок', false),
                                                    ('Футляр', false),
                                                    ('Салфетка', false)
    ON CONFLICT (name) DO NOTHING;

INSERT INTO accessory_materials (name, is_archived) VALUES
                                                        ('Ткань', false),
                                                        ('Микрофибра', false),
                                                        ('Кожа', false),
                                                        ('Замша', false)
    ON CONFLICT (name) DO NOTHING;