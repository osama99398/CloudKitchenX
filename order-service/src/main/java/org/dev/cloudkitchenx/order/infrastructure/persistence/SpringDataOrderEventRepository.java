package org.dev.cloudkitchenx.order.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SpringDataOrderEventRepository extends JpaRepository<OrderDomainEventEntity, UUID> {

    List<OrderDomainEventEntity> findByOrderIdOrderByOccurredAtAscEventIdAsc(UUID orderId);

    int countByOrderId(UUID orderId);
}

