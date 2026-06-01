package org.dev.cloudkitchenx.order.domain;

import java.util.Optional;
import java.util.UUID;

public interface OrderRepository {

    PlacedOrder save(PlacedOrder placedOrder);

    Optional<PlacedOrder> findById(UUID orderId);

    Optional<PlacedOrder> findByIdempotencyKey(String idempotencyKey);
}

