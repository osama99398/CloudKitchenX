package org.dev.cloudkitchenx.order.infrastructure.persistence;

import org.dev.cloudkitchenx.order.domain.OrderDomainEvent;
import org.dev.cloudkitchenx.order.domain.OrderEventRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public class JpaOrderEventRepository implements OrderEventRepository {

    private final SpringDataOrderEventRepository springDataOrderEventRepository;

    public JpaOrderEventRepository(SpringDataOrderEventRepository springDataOrderEventRepository) {
        this.springDataOrderEventRepository = springDataOrderEventRepository;
    }

    @Override
    public OrderDomainEvent save(OrderDomainEvent orderDomainEvent) {
        OrderDomainEventEntity entity = new OrderDomainEventEntity();
        entity.setEventId(orderDomainEvent.eventId());
        entity.setOrderId(orderDomainEvent.orderId());
        entity.setEventType(orderDomainEvent.eventType());
        entity.setEventVersion(orderDomainEvent.eventVersion());
        entity.setCorrelationId(orderDomainEvent.correlationId());
        entity.setCausationId(orderDomainEvent.causationId());
        entity.setPayload(orderDomainEvent.payload());
        entity.setOccurredAt(orderDomainEvent.occurredAt());
        return toDomain(springDataOrderEventRepository.save(entity));
    }

    @Override
    public List<OrderDomainEvent> findByOrderId(UUID orderId) {
        return springDataOrderEventRepository.findByOrderIdOrderByOccurredAtAscEventIdAsc(orderId)
                .stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    public int countByOrderId(UUID orderId) {
        return springDataOrderEventRepository.countByOrderId(orderId);
    }

    private OrderDomainEvent toDomain(OrderDomainEventEntity entity) {
        return new OrderDomainEvent(
                entity.getEventId(),
                entity.getOrderId(),
                entity.getEventType(),
                entity.getEventVersion(),
                entity.getCorrelationId(),
                entity.getCausationId(),
                entity.getPayload(),
                entity.getOccurredAt()
        );
    }
}

