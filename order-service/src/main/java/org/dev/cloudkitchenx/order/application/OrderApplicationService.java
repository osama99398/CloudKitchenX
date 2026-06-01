package org.dev.cloudkitchenx.order.application;

import org.dev.cloudkitchenx.order.domain.OrderDomainEvent;
import org.dev.cloudkitchenx.order.domain.OrderEventRepository;
import org.dev.cloudkitchenx.order.domain.OrderRepository;
import org.dev.cloudkitchenx.order.domain.OrderSummary;
import org.dev.cloudkitchenx.order.domain.OrderSummaryRepository;
import org.dev.cloudkitchenx.order.domain.PaymentSimulationMode;
import org.dev.cloudkitchenx.order.domain.PlacedOrder;
import org.dev.cloudkitchenx.shared.exception.DomainException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class OrderApplicationService {

    private final OrderSagaOrchestrator orderSagaOrchestrator;
    private final OrderRepository orderRepository;
    private final OrderEventRepository orderEventRepository;
    private final OrderSummaryRepository orderSummaryRepository;
    private final OrderProjectionReplayService orderProjectionReplayService;

    public OrderApplicationService(OrderSagaOrchestrator orderSagaOrchestrator,
                                   OrderRepository orderRepository,
                                   OrderEventRepository orderEventRepository,
                                   OrderSummaryRepository orderSummaryRepository,
                                   OrderProjectionReplayService orderProjectionReplayService) {
        this.orderSagaOrchestrator = orderSagaOrchestrator;
        this.orderRepository = orderRepository;
        this.orderEventRepository = orderEventRepository;
        this.orderSummaryRepository = orderSummaryRepository;
        this.orderProjectionReplayService = orderProjectionReplayService;
    }

    public PlacedOrder placeOrder(UUID customerUserId,
                                  UUID restaurantId,
                                  String idempotencyKey,
                                  PaymentSimulationMode paymentSimulationMode,
                                  List<OrderSagaOrchestrator.PlaceOrderLineCommand> orderLines) {
        return orderSagaOrchestrator.placeOrder(customerUserId, restaurantId, idempotencyKey, paymentSimulationMode, orderLines);
    }

    public PlacedOrder getOrder(UUID orderId) {
        return orderRepository.findById(orderId)
                .orElseThrow(() -> new DomainException("ORDER_NOT_FOUND", "Order was not found.", HttpStatus.NOT_FOUND));
    }

    public List<OrderDomainEvent> getTimeline(UUID orderId) {
        if (orderRepository.findById(orderId).isEmpty()) {
            throw new DomainException("ORDER_NOT_FOUND", "Order was not found.", HttpStatus.NOT_FOUND);
        }
        return orderEventRepository.findByOrderId(orderId);
    }

    public OrderSummary getSummary(UUID orderId) {
        return orderSummaryRepository.findByOrderId(orderId)
                .orElseThrow(() -> new DomainException("ORDER_SUMMARY_NOT_FOUND", "Order summary was not found.", HttpStatus.NOT_FOUND));
    }

    public OrderSummary replaySummary(UUID orderId) {
        return orderProjectionReplayService.rebuildProjection(orderId);
    }
}


