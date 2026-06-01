CREATE SCHEMA IF NOT EXISTS restaurants;

CREATE TABLE IF NOT EXISTS restaurants.restaurants (
    restaurant_id UUID PRIMARY KEY,
    owner_user_id UUID NOT NULL,
    name VARCHAR(120) NOT NULL,
    cuisine VARCHAR(80) NOT NULL,
    active BOOLEAN NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_restaurants_owner_user_id
    ON restaurants.restaurants (owner_user_id);

CREATE TABLE IF NOT EXISTS restaurants.restaurant_menu_items (
    restaurant_id UUID NOT NULL,
    menu_item_id UUID NOT NULL,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(240) NOT NULL,
    price NUMERIC(10,2) NOT NULL,
    available BOOLEAN NOT NULL,
    CONSTRAINT fk_restaurant_menu_items_restaurant FOREIGN KEY (restaurant_id)
        REFERENCES restaurants.restaurants (restaurant_id) ON DELETE CASCADE
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_restaurant_menu_items_menu_item_id
    ON restaurants.restaurant_menu_items (menu_item_id);

CREATE INDEX IF NOT EXISTS idx_restaurant_menu_items_restaurant_id
    ON restaurants.restaurant_menu_items (restaurant_id);

CREATE TABLE IF NOT EXISTS restaurants.inventory_items (
    inventory_item_id UUID PRIMARY KEY,
    restaurant_id UUID NOT NULL,
    menu_item_id UUID NOT NULL,
    item_name VARCHAR(120) NOT NULL,
    available_quantity INTEGER NOT NULL,
    reorder_threshold INTEGER NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_inventory_items_restaurant FOREIGN KEY (restaurant_id)
        REFERENCES restaurants.restaurants (restaurant_id) ON DELETE CASCADE
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_inventory_items_restaurant_menu_item
    ON restaurants.inventory_items (restaurant_id, menu_item_id);

CREATE INDEX IF NOT EXISTS idx_inventory_items_menu_item_id
    ON restaurants.inventory_items (menu_item_id);

