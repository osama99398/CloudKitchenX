package org.dev.cloudkitchenx.order.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SpringDataPlacedOrderRepository extends JpaRepository<PlacedOrderEntity, UUID> {

    Optional<PlacedOrderEntity> findByIdempotencyKey(String idempotencyKey);
}

