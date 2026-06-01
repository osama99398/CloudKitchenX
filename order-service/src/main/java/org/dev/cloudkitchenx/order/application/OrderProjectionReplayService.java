package org.dev.cloudkitchenx.order.application;

import org.dev.cloudkitchenx.order.domain.OrderDomainEvent;
import org.dev.cloudkitchenx.order.domain.OrderEventRepository;
import org.dev.cloudkitchenx.order.domain.OrderEventType;
import org.dev.cloudkitchenx.order.domain.OrderPaymentStatus;
import org.dev.cloudkitchenx.order.domain.OrderRepository;
import org.dev.cloudkitchenx.order.domain.OrderSummary;
import org.dev.cloudkitchenx.order.domain.OrderSummaryRepository;
import org.dev.cloudkitchenx.order.domain.PlacedOrder;
import org.dev.cloudkitchenx.shared.exception.DomainException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class OrderProjectionReplayService {

    private final OrderRepository orderRepository;
    private final OrderEventRepository orderEventRepository;
    private final OrderSummaryRepository orderSummaryRepository;
    private final OrderProjectionService orderProjectionService;

    public OrderProjectionReplayService(OrderRepository orderRepository,
                                        OrderEventRepository orderEventRepository,
                                        OrderSummaryRepository orderSummaryRepository,
                                        OrderProjectionService orderProjectionService) {
        this.orderRepository = orderRepository;
        this.orderEventRepository = orderEventRepository;
        this.orderSummaryRepository = orderSummaryRepository;
        this.orderProjectionService = orderProjectionService;
    }

    @Transactional
    public OrderSummary rebuildProjection(UUID orderId) {
        PlacedOrder placedOrder = orderRepository.findById(orderId)
                .orElseThrow(() -> new DomainException("ORDER_NOT_FOUND", "Order was not found.", HttpStatus.NOT_FOUND));

        List<OrderDomainEvent> orderDomainEvents = orderEventRepository.findByOrderId(orderId);
        if (orderDomainEvents.isEmpty()) {
            throw new DomainException("ORDER_EVENTS_NOT_FOUND",
                    "Order events were not found for projection replay.",
                    HttpStatus.NOT_FOUND);
        }

        orderSummaryRepository.deleteByOrderId(orderId);

        OrderPaymentStatus paymentStatus = OrderPaymentStatus.NOT_STARTED;
        for (OrderDomainEvent orderDomainEvent : orderDomainEvents) {
            paymentStatus = resolvePaymentStatus(paymentStatus, orderDomainEvent.eventType());
            orderProjectionService.project(orderDomainEvent, placedOrder, paymentStatus);
        }

        return orderSummaryRepository.findByOrderId(orderId)
                .orElseThrow(() -> new DomainException("ORDER_SUMMARY_NOT_FOUND",
                        "Order summary was not rebuilt during replay.",
                        HttpStatus.INTERNAL_SERVER_ERROR));
    }

    private OrderPaymentStatus resolvePaymentStatus(OrderPaymentStatus current, OrderEventType eventType) {
        return switch (eventType) {
            case PAYMENT_REQUESTED -> OrderPaymentStatus.PENDING;
            case PAYMENT_COMPLETED -> OrderPaymentStatus.AUTHORIZED;
            case PAYMENT_FAILED -> OrderPaymentStatus.FAILED;
            case PAYMENT_REFUNDED -> OrderPaymentStatus.REFUNDED;
            default -> current;
        };
    }
}

