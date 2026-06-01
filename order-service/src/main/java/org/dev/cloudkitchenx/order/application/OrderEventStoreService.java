package org.dev.cloudkitchenx.order.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.order.domain.OrderDomainEvent;
import org.dev.cloudkitchenx.order.domain.OrderEventRepository;
import org.dev.cloudkitchenx.order.domain.OrderEventType;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Service
public class OrderEventStoreService {

    private final OrderEventRepository orderEventRepository;
    private final ObjectMapper objectMapper;

    public OrderEventStoreService(OrderEventRepository orderEventRepository,
                                  ObjectMapper objectMapper) {
        this.orderEventRepository = orderEventRepository;
        this.objectMapper = objectMapper;
    }

    public OrderDomainEvent appendEvent(UUID orderId,
                                        OrderEventType eventType,
                                        String correlationId,
                                        String causationId,
                                        Map<String, Object> payload) {
        int nextVersion = orderEventRepository.countByOrderId(orderId) + 1;
        OrderDomainEvent orderDomainEvent = new OrderDomainEvent(
                UUID.randomUUID(),
                orderId,
                eventType,
                nextVersion,
                correlationId,
                causationId,
                toJson(payload),
                Instant.now()
        );
        return orderEventRepository.save(orderDomainEvent);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Failed to serialise event payload.", exception);
        }
    }
}

