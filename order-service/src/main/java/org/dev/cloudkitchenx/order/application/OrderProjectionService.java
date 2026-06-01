package org.dev.cloudkitchenx.order.application;

import org.dev.cloudkitchenx.order.domain.OrderDomainEvent;
import org.dev.cloudkitchenx.order.domain.OrderPaymentStatus;
import org.dev.cloudkitchenx.order.domain.OrderSummary;
import org.dev.cloudkitchenx.order.domain.OrderSummaryRepository;
import org.dev.cloudkitchenx.order.domain.PlacedOrder;
import org.springframework.stereotype.Service;

@Service
public class OrderProjectionService {

    private final OrderSummaryRepository orderSummaryRepository;

    public OrderProjectionService(OrderSummaryRepository orderSummaryRepository) {
        this.orderSummaryRepository = orderSummaryRepository;
    }

    public void project(OrderDomainEvent orderDomainEvent, PlacedOrder placedOrder, OrderPaymentStatus paymentStatus) {
        OrderSummary existingSummary = orderSummaryRepository.findByOrderId(placedOrder.orderId()).orElse(null);
        OrderPaymentStatus resolvedPaymentStatus = paymentStatus != null
                ? paymentStatus
                : existingSummary != null ? existingSummary.paymentStatus() : OrderPaymentStatus.NOT_STARTED;

        OrderSummary orderSummary = new OrderSummary(
                placedOrder.orderId(),
                placedOrder.customerUserId(),
                placedOrder.restaurantId(),
                placedOrder.idempotencyKey(),
                placedOrder.status(),
                resolvedPaymentStatus,
                placedOrder.totalAmount(),
                placedOrder.orderLines().size(),
                orderDomainEvent.eventType(),
                placedOrder.failureReason(),
                existingSummary == null ? placedOrder.createdAt() : existingSummary.createdAt(),
                placedOrder.updatedAt()
        );
        orderSummaryRepository.save(orderSummary);
    }
}

