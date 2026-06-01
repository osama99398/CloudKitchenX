package org.dev.cloudkitchenx.order.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface SpringDataOrderSummaryRepository extends JpaRepository<OrderSummaryViewEntity, UUID> {

    void deleteByOrderId(UUID orderId);
}

