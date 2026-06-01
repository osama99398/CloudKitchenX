package org.dev.cloudkitchenx.delivery.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SpringDataDeliveryAssignmentRepository extends JpaRepository<DeliveryAssignmentEntity, UUID> {

    Optional<DeliveryAssignmentEntity> findByOrderId(UUID orderId);
}

