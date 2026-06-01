package org.dev.cloudkitchenx.order.application;

import org.dev.cloudkitchenx.order.domain.OrderDomainEvent;
import org.dev.cloudkitchenx.order.domain.OrderEventType;
import org.dev.cloudkitchenx.order.domain.OrderPaymentStatus;
import org.dev.cloudkitchenx.order.domain.OrderRepository;
import org.dev.cloudkitchenx.order.domain.OrderStatus;
import org.dev.cloudkitchenx.order.domain.PaymentSimulationMode;
import org.dev.cloudkitchenx.order.domain.PlacedOrder;
import org.dev.cloudkitchenx.shared.events.order.OrderConfirmedEvent;
import org.dev.cloudkitchenx.shared.events.payment.PaymentRequestedEvent;
import org.dev.cloudkitchenx.shared.events.payment.PaymentRefundRequestedEvent;
import org.dev.cloudkitchenx.shared.events.restaurant.InventoryReservationRequestedEvent;
import org.dev.cloudkitchenx.shared.exception.DomainException;
import org.dev.cloudkitchenx.shared.web.CorrelationContext;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class OrderSagaExecutionService {

    private final OrderRepository orderRepository;
    private final RestaurantCatalogClient restaurantCatalogClient;
    private final OrderEventStoreService orderEventStoreService;
    private final OrderProjectionService orderProjectionService;
    private final OrderRequestPublisher orderRequestPublisher;
    private final OrderEventPublisher orderEventPublisher;
    private final OrderMetrics orderMetrics;

    public OrderSagaExecutionService(OrderRepository orderRepository,
                                     RestaurantCatalogClient restaurantCatalogClient,
                                     OrderEventStoreService orderEventStoreService,
                                     OrderProjectionService orderProjectionService,
                                     OrderRequestPublisher orderRequestPublisher,
                                     OrderEventPublisher orderEventPublisher,
                                     OrderMetrics orderMetrics) {
        this.orderRepository = orderRepository;
        this.restaurantCatalogClient = restaurantCatalogClient;
        this.orderEventStoreService = orderEventStoreService;
        this.orderProjectionService = orderProjectionService;
        this.orderRequestPublisher = orderRequestPublisher;
        this.orderEventPublisher = orderEventPublisher;
        this.orderMetrics = orderMetrics;
    }

    @Transactional
    public PlacedOrder placeOrder(UUID customerUserId,
                                  UUID restaurantId,
                                  String idempotencyKey,
                                  PaymentSimulationMode paymentSimulationMode,
                                  List<OrderSagaOrchestrator.PlaceOrderLineCommand> orderLines) {
        PlacedOrder existingOrder = orderRepository.findByIdempotencyKey(idempotencyKey).orElse(null);
        if (existingOrder != null) {
            return existingOrder;
        }

        if (orderLines.isEmpty()) {
            throw new DomainException("ORDER_EMPTY", "Order must contain at least one item.", HttpStatus.BAD_REQUEST);
        }

        RestaurantCatalogClient.ResolvedRestaurant restaurant = restaurantCatalogClient.getRestaurant(restaurantId);
        if (!restaurant.active()) {
            throw new DomainException("RESTAURANT_INACTIVE", "Restaurant is currently inactive.", HttpStatus.CONFLICT);
        }

        List<PlacedOrder.OrderLine> resolvedLines = orderLines.stream()
                .map(orderLine -> resolveLine(restaurant, orderLine))
                .toList();

        BigDecimal totalAmount = resolvedLines.stream()
                .map(PlacedOrder.OrderLine::lineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        SagaCursor sagaCursor = new SagaCursor(CorrelationContext.current());
        PlacedOrder placedOrder = orderRepository.save(new PlacedOrder(
                UUID.randomUUID(),
                customerUserId,
                restaurantId,
                idempotencyKey,
                OrderStatus.CREATED,
                null,
                null,
                totalAmount,
                resolvedLines,
                Instant.now(),
                Instant.now()
        ));

        appendAndProject(sagaCursor, placedOrder, OrderEventType.ORDER_CREATED, OrderPaymentStatus.NOT_STARTED, Map.of(
                "step", OrderSagaStep.ORDER_CREATED.name(),
                "status", placedOrder.status().name(),
                "lineItemCount", placedOrder.orderLines().size(),
                "totalAmount", placedOrder.totalAmount()
        ));

        placedOrder = orderRepository.save(placedOrder.transitionTo(OrderStatus.PAYMENT_PENDING, null, null));
        appendAndProject(sagaCursor, placedOrder, OrderEventType.PAYMENT_REQUESTED, OrderPaymentStatus.PENDING, Map.of(
                "step", OrderSagaStep.PAYMENT_REQUESTED.name(),
                "status", placedOrder.status().name(),
                "paymentSimulationMode", paymentSimulationMode.name()
        ));
        orderRequestPublisher.publishPaymentRequested(new PaymentRequestedEvent(
                placedOrder.orderId(),
                placedOrder.idempotencyKey(),
                placedOrder.totalAmount(),
                paymentSimulationMode.name(),
                Instant.now(),
                sagaCursor.correlationId()
        ));
        return placedOrder;
    }

    @Transactional
    public PlacedOrder handlePaymentCompleted(UUID orderId,
                                              UUID paymentId,
                                              int attemptCount,
                                              String externalReference,
                                              String correlationId) {
        PlacedOrder placedOrder = getOrder(orderId);
        if (placedOrder.status() != OrderStatus.PAYMENT_PENDING) {
            return placedOrder;
        }

        SagaCursor sagaCursor = new SagaCursor(correlationId);
        placedOrder = orderRepository.save(placedOrder.transitionTo(OrderStatus.PAYMENT_COMPLETED, paymentId, null));
        appendAndProject(sagaCursor, placedOrder, OrderEventType.PAYMENT_COMPLETED, OrderPaymentStatus.AUTHORIZED, Map.of(
                "step", OrderSagaStep.PAYMENT_COMPLETED.name(),
                "paymentId", paymentId,
                "attemptCount", attemptCount,
                "externalReference", externalReference
        ));

        appendAndProject(sagaCursor, placedOrder, OrderEventType.INVENTORY_RESERVATION_REQUESTED, OrderPaymentStatus.AUTHORIZED, Map.of(
                "step", OrderSagaStep.INVENTORY_RESERVATION_REQUESTED.name(),
                "requestedLines", placedOrder.orderLines().size()
        ));
        orderRequestPublisher.publishInventoryReservationRequested(new InventoryReservationRequestedEvent(
                placedOrder.orderId(),
                placedOrder.restaurantId(),
                placedOrder.orderLines().stream()
                        .map(line -> new InventoryReservationRequestedEvent.ReservationLine(line.menuItemId(), line.quantity()))
                        .toList(),
                Instant.now(),
                correlationId
        ));
        return placedOrder;
    }

    @Transactional
    public PlacedOrder handlePaymentFailed(UUID orderId,
                                           UUID paymentId,
                                           String reasonCode,
                                           int attemptCount,
                                           String correlationId) {
        PlacedOrder placedOrder = getOrder(orderId);
        if (placedOrder.status() == OrderStatus.FAILED || placedOrder.status() == OrderStatus.CANCELLED) {
            return placedOrder;
        }

        SagaCursor sagaCursor = new SagaCursor(correlationId);
        placedOrder = orderRepository.save(placedOrder.transitionTo(OrderStatus.FAILED, paymentId, reasonCode));
        appendAndProject(sagaCursor, placedOrder, OrderEventType.PAYMENT_FAILED, OrderPaymentStatus.FAILED, Map.of(
                "step", OrderSagaStep.FAILED.name(),
                "paymentId", paymentId,
                "attemptCount", attemptCount,
                "failureReason", reasonCode
        ));
        appendAndProject(sagaCursor, placedOrder, OrderEventType.ORDER_FAILED, OrderPaymentStatus.FAILED, Map.of(
                "step", OrderSagaStep.FAILED.name(),
                "status", placedOrder.status().name(),
                "failureReason", placedOrder.failureReason()
        ));
        incrementAfterCommit(orderMetrics::incrementOrdersFailed);
        return placedOrder;
    }

    @Transactional
    public PlacedOrder handleInventoryReserved(UUID orderId,
                                               UUID paymentId,
                                               UUID inventoryItemId,
                                               UUID menuItemId,
                                               int reservedQuantity,
                                               int remainingQuantity,
                                               String correlationId) {
        PlacedOrder placedOrder = getOrder(orderId);
        if (placedOrder.status() == OrderStatus.RESTAURANT_CONFIRMED) {
            return placedOrder;
        }
        if (placedOrder.status() != OrderStatus.PAYMENT_COMPLETED) {
            return placedOrder;
        }

        SagaCursor sagaCursor = new SagaCursor(correlationId);
        appendAndProject(sagaCursor, placedOrder, OrderEventType.INVENTORY_RESERVED, OrderPaymentStatus.AUTHORIZED, Map.of(
                "step", OrderSagaStep.INVENTORY_RESERVED.name(),
                "inventoryItemId", inventoryItemId,
                "menuItemId", menuItemId,
                "reservedQuantity", reservedQuantity,
                "remainingQuantity", remainingQuantity
        ));

        placedOrder = orderRepository.save(placedOrder.transitionTo(OrderStatus.RESTAURANT_CONFIRMED, paymentId, null));
        appendAndProject(sagaCursor, placedOrder, OrderEventType.ORDER_CONFIRMED, OrderPaymentStatus.AUTHORIZED, Map.of(
                "step", OrderSagaStep.ORDER_CONFIRMED.name(),
                "status", placedOrder.status().name(),
                "paymentId", paymentId
        ));
        orderEventPublisher.publishOrderConfirmed(new OrderConfirmedEvent(
                placedOrder.orderId(),
                placedOrder.customerUserId(),
                placedOrder.restaurantId(),
                Instant.now(),
                correlationId
        ));
        incrementAfterCommit(orderMetrics::incrementOrdersPlaced);
        return placedOrder;
    }

    @Transactional
    public PlacedOrder handleDeliveryAgentAssigned(UUID orderId,
                                                   UUID assignmentId,
                                                   UUID agentId,
                                                   String agentName,
                                                   String correlationId) {
        PlacedOrder placedOrder = getOrder(orderId);
        if (placedOrder.status() == OrderStatus.DELIVERED
                || placedOrder.status() == OrderStatus.PICKED_UP
                || placedOrder.status() == OrderStatus.DISPATCHED
                || placedOrder.status() == OrderStatus.AGENT_ASSIGNED) {
            return placedOrder;
        }
        if (placedOrder.status() != OrderStatus.RESTAURANT_CONFIRMED) {
            return placedOrder;
        }

        SagaCursor sagaCursor = new SagaCursor(correlationId);
        placedOrder = orderRepository.save(placedOrder.transitionTo(OrderStatus.AGENT_ASSIGNED, placedOrder.paymentId(), null));
        appendAndProject(sagaCursor, placedOrder, OrderEventType.DELIVERY_AGENT_ASSIGNED, OrderPaymentStatus.AUTHORIZED, Map.of(
                "assignmentId", assignmentId,
                "agentId", agentId,
                "agentName", agentName,
                "status", placedOrder.status().name()
        ));
        return placedOrder;
    }

    @Transactional
    public PlacedOrder handleOrderDispatched(UUID orderId,
                                             UUID assignmentId,
                                             UUID agentId,
                                             String correlationId) {
        PlacedOrder placedOrder = getOrder(orderId);
        if (placedOrder.status() == OrderStatus.DELIVERED
                || placedOrder.status() == OrderStatus.PICKED_UP
                || placedOrder.status() == OrderStatus.DISPATCHED) {
            return placedOrder;
        }
        if (placedOrder.status() != OrderStatus.RESTAURANT_CONFIRMED && placedOrder.status() != OrderStatus.AGENT_ASSIGNED) {
            return placedOrder;
        }

        SagaCursor sagaCursor = new SagaCursor(correlationId);
        placedOrder = orderRepository.save(placedOrder.transitionTo(OrderStatus.DISPATCHED, placedOrder.paymentId(), null));
        appendAndProject(sagaCursor, placedOrder, OrderEventType.ORDER_DISPATCHED, OrderPaymentStatus.AUTHORIZED, Map.of(
                "assignmentId", assignmentId,
                "agentId", agentId,
                "status", placedOrder.status().name()
        ));
        return placedOrder;
    }

    @Transactional
    public PlacedOrder handleOrderPickedUp(UUID orderId,
                                           UUID assignmentId,
                                           UUID agentId,
                                           String correlationId) {
        PlacedOrder placedOrder = getOrder(orderId);
        if (placedOrder.status() == OrderStatus.DELIVERED || placedOrder.status() == OrderStatus.PICKED_UP) {
            return placedOrder;
        }
        if (placedOrder.status() != OrderStatus.RESTAURANT_CONFIRMED
                && placedOrder.status() != OrderStatus.AGENT_ASSIGNED
                && placedOrder.status() != OrderStatus.DISPATCHED) {
            return placedOrder;
        }

        SagaCursor sagaCursor = new SagaCursor(correlationId);
        placedOrder = orderRepository.save(placedOrder.transitionTo(OrderStatus.PICKED_UP, placedOrder.paymentId(), null));
        appendAndProject(sagaCursor, placedOrder, OrderEventType.ORDER_PICKED_UP, OrderPaymentStatus.AUTHORIZED, Map.of(
                "assignmentId", assignmentId,
                "agentId", agentId,
                "status", placedOrder.status().name()
        ));
        return placedOrder;
    }

    @Transactional
    public PlacedOrder handleOrderDelivered(UUID orderId,
                                            UUID assignmentId,
                                            UUID agentId,
                                            String correlationId) {
        PlacedOrder placedOrder = getOrder(orderId);
        if (placedOrder.status() == OrderStatus.DELIVERED) {
            return placedOrder;
        }
        if (placedOrder.status() != OrderStatus.RESTAURANT_CONFIRMED
                && placedOrder.status() != OrderStatus.AGENT_ASSIGNED
                && placedOrder.status() != OrderStatus.DISPATCHED
                && placedOrder.status() != OrderStatus.PICKED_UP) {
            return placedOrder;
        }

        SagaCursor sagaCursor = new SagaCursor(correlationId);
        placedOrder = orderRepository.save(placedOrder.transitionTo(OrderStatus.DELIVERED, placedOrder.paymentId(), null));
        appendAndProject(sagaCursor, placedOrder, OrderEventType.ORDER_DELIVERED, OrderPaymentStatus.AUTHORIZED, Map.of(
                "assignmentId", assignmentId,
                "agentId", agentId,
                "status", placedOrder.status().name()
        ));
        return placedOrder;
    }

    @Transactional
    public PlacedOrder handleInventoryReservationFailed(UUID orderId,
                                                        UUID paymentId,
                                                        UUID menuItemId,
                                                        int requestedQuantity,
                                                        String reasonCode,
                                                        String correlationId) {
        PlacedOrder placedOrder = getOrder(orderId);
        if (placedOrder.status() == OrderStatus.CANCELLED) {
            return placedOrder;
        }
        if (placedOrder.status() != OrderStatus.PAYMENT_COMPLETED) {
            return placedOrder;
        }

        SagaCursor sagaCursor = new SagaCursor(correlationId);
        appendAndProject(sagaCursor, placedOrder, OrderEventType.INVENTORY_RESERVATION_FAILED, OrderPaymentStatus.AUTHORIZED, Map.of(
                "step", OrderSagaStep.COMPENSATED.name(),
                "menuItemId", menuItemId,
                "requestedQuantity", requestedQuantity,
                "failureReason", reasonCode
        ));

        if (paymentId != null) {
            orderRequestPublisher.publishPaymentRefundRequested(new PaymentRefundRequestedEvent(
                    placedOrder.orderId(),
                    paymentId,
                    "Compensation executed because inventory reservation failed: " + reasonCode,
                    Instant.now(),
                    correlationId
            ));
            appendAndProject(sagaCursor, placedOrder, OrderEventType.PAYMENT_REFUNDED, OrderPaymentStatus.REFUNDED, Map.of(
                    "step", OrderSagaStep.COMPENSATED.name(),
                    "paymentId", paymentId,
                    "reason", reasonCode
            ));
        }

        placedOrder = orderRepository.save(placedOrder.transitionTo(OrderStatus.CANCELLED, paymentId, reasonCode));
        appendAndProject(sagaCursor, placedOrder, OrderEventType.ORDER_CANCELLED, OrderPaymentStatus.REFUNDED, Map.of(
                "step", OrderSagaStep.COMPENSATED.name(),
                "status", placedOrder.status().name(),
                "failureReason", placedOrder.failureReason()
        ));
        incrementAfterCommit(orderMetrics::incrementOrdersFailed);
        return placedOrder;
    }

    private void appendAndProject(SagaCursor sagaCursor,
                                  PlacedOrder placedOrder,
                                  OrderEventType eventType,
                                  OrderPaymentStatus paymentStatus,
                                  Map<String, Object> payload) {
        OrderDomainEvent orderDomainEvent = orderEventStoreService.appendEvent(
                placedOrder.orderId(),
                eventType,
                sagaCursor.correlationId(),
                sagaCursor.lastEventId(),
                payload
        );
        sagaCursor.lastEventId = orderDomainEvent.eventId().toString();
        orderProjectionService.project(orderDomainEvent, placedOrder, paymentStatus);
    }

    private PlacedOrder.OrderLine resolveLine(RestaurantCatalogClient.ResolvedRestaurant restaurant,
                                              OrderSagaOrchestrator.PlaceOrderLineCommand orderLine) {
        if (orderLine.quantity() <= 0) {
            throw new DomainException("ORDER_INVALID_QUANTITY",
                    "Order quantities must be greater than zero.", HttpStatus.BAD_REQUEST);
        }

        RestaurantCatalogClient.ResolvedMenuItem menuItem = restaurant.menuItems().stream()
                .filter(item -> item.menuItemId().equals(orderLine.menuItemId()))
                .findFirst()
                .orElseThrow(() -> new DomainException("MENU_ITEM_NOT_FOUND",
                        "Menu item was not found for the restaurant.", HttpStatus.NOT_FOUND));

        if (!menuItem.available()) {
            throw new DomainException("MENU_ITEM_UNAVAILABLE",
                    "Menu item is currently unavailable.", HttpStatus.CONFLICT);
        }

        BigDecimal lineTotal = menuItem.price().multiply(BigDecimal.valueOf(orderLine.quantity()));
        return new PlacedOrder.OrderLine(
                menuItem.menuItemId(),
                menuItem.name(),
                orderLine.quantity(),
                menuItem.price(),
                lineTotal
        );
    }

    private PlacedOrder getOrder(UUID orderId) {
        return orderRepository.findById(orderId)
                .orElseThrow(() -> new DomainException("ORDER_NOT_FOUND", "Order was not found.", HttpStatus.NOT_FOUND));
    }

    private void incrementAfterCommit(Runnable runnable) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    runnable.run();
                }
            });
            return;
        }

        runnable.run();
    }

    private static final class SagaCursor {
        private final String correlationId;
        private String lastEventId;

        private SagaCursor(String correlationId) {
            this.correlationId = correlationId == null || correlationId.isBlank() ? CorrelationContext.current() : correlationId;
        }

        private String correlationId() {
            return correlationId;
        }

        private String lastEventId() {
            return lastEventId;
        }
    }
}


