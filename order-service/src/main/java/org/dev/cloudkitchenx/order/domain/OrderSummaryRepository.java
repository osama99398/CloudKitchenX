package org.dev.cloudkitchenx.order.domain;

import java.util.Optional;
import java.util.UUID;

public interface OrderSummaryRepository {

    OrderSummary save(OrderSummary orderSummary);

    Optional<OrderSummary> findByOrderId(UUID orderId);

    void deleteByOrderId(UUID orderId);
}

