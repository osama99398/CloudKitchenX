package org.dev.cloudkitchenx.delivery.infrastructure.persistence;

import org.dev.cloudkitchenx.delivery.domain.DeliveryAgentStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SpringDataDeliveryAgentRepository extends JpaRepository<DeliveryAgentEntity, UUID> {

    List<DeliveryAgentEntity> findAllByCurrentStatus(DeliveryAgentStatus currentStatus);

    List<DeliveryAgentEntity> findAllByOrderByCreatedAtAsc();
}

