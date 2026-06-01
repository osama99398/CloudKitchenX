package org.dev.cloudkitchenx.order.domain;

import java.util.List;
import java.util.UUID;

public interface OrderEventRepository {

    OrderDomainEvent save(OrderDomainEvent orderDomainEvent);

    java.util.List<OrderDomainEvent> findByOrderId(UUID orderId);

    int countByOrderId(UUID orderId);
}

