package org.dev.cloudkitchenx.order.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.dev.cloudkitchenx.order.application.OrderApplicationService;
import org.dev.cloudkitchenx.order.application.OrderSagaOrchestrator;
import org.dev.cloudkitchenx.order.domain.OrderDomainEvent;
import org.dev.cloudkitchenx.order.domain.OrderSummary;
import org.dev.cloudkitchenx.order.domain.PaymentSimulationMode;
import org.dev.cloudkitchenx.order.domain.PlacedOrder;
import org.dev.cloudkitchenx.shared.api.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/orders")
public class OrderController {

    private final OrderApplicationService orderApplicationService;

    public OrderController(OrderApplicationService orderApplicationService) {
        this.orderApplicationService = orderApplicationService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<OrderResponse> placeOrder(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody PlaceOrderRequest request) {
        PlacedOrder placedOrder = orderApplicationService.placeOrder(
                request.customerUserId(),
                request.restaurantId(),
                idempotencyKey == null || idempotencyKey.isBlank() ? UUID.randomUUID().toString() : idempotencyKey,
                request.paymentSimulationMode(),
                request.orderLines().stream()
                        .map(line -> new OrderSagaOrchestrator.PlaceOrderLineCommand(line.menuItemId(), line.quantity()))
                        .toList()
        );
        return ApiResponse.success(OrderResponse.from(placedOrder));
    }

    @GetMapping("/{orderId}")
    public ApiResponse<OrderResponse> getOrder(@PathVariable UUID orderId) {
        return ApiResponse.success(OrderResponse.from(orderApplicationService.getOrder(orderId)));
    }

    @GetMapping("/{orderId}/timeline")
    public ApiResponse<List<OrderEventResponse>> getTimeline(@PathVariable UUID orderId) {
        return ApiResponse.success(orderApplicationService.getTimeline(orderId).stream().map(OrderEventResponse::from).toList());
    }

    @GetMapping("/{orderId}/summary")
    public ApiResponse<OrderSummaryResponse> getSummary(@PathVariable UUID orderId) {
        return ApiResponse.success(OrderSummaryResponse.from(orderApplicationService.getSummary(orderId)));
    }

    @PostMapping("/{orderId}/summary/replay")
    public ApiResponse<OrderSummaryResponse> replaySummary(@PathVariable UUID orderId) {
        return ApiResponse.success(OrderSummaryResponse.from(orderApplicationService.replaySummary(orderId)));
    }

    public record PlaceOrderRequest(
            @NotNull UUID customerUserId,
            @NotNull UUID restaurantId,
            @NotNull PaymentSimulationMode paymentSimulationMode,
            @NotEmpty List<PlaceOrderLineRequest> orderLines
    ) {
    }

    public record PlaceOrderLineRequest(@NotNull UUID menuItemId, @Min(1) int quantity) {
    }

    public record OrderResponse(
            String orderId,
            String customerUserId,
            String restaurantId,
            String idempotencyKey,
            String status,
            String paymentId,
            String failureReason,
            BigDecimal totalAmount,
            List<OrderLineResponse> orderLines,
            String createdAt,
            String updatedAt
    ) {
        private static OrderResponse from(PlacedOrder placedOrder) {
            return new OrderResponse(
                    placedOrder.orderId().toString(),
                    placedOrder.customerUserId().toString(),
                    placedOrder.restaurantId().toString(),
                    placedOrder.idempotencyKey(),
                    placedOrder.status().name(),
                    placedOrder.paymentId() == null ? null : placedOrder.paymentId().toString(),
                    placedOrder.failureReason(),
                    placedOrder.totalAmount(),
                    placedOrder.orderLines().stream().map(OrderLineResponse::from).toList(),
                    placedOrder.createdAt().toString(),
                    placedOrder.updatedAt().toString()
            );
        }
    }

    public record OrderLineResponse(String menuItemId, String itemName, int quantity, BigDecimal unitPrice, BigDecimal lineTotal) {
        private static OrderLineResponse from(PlacedOrder.OrderLine orderLine) {
            return new OrderLineResponse(
                    orderLine.menuItemId().toString(),
                    orderLine.itemName(),
                    orderLine.quantity(),
                    orderLine.unitPrice(),
                    orderLine.lineTotal()
            );
        }
    }

    public record OrderEventResponse(String eventId, String orderId, String eventType, int eventVersion, String correlationId,
                                     String causationId, String payload, String occurredAt) {
        private static OrderEventResponse from(OrderDomainEvent orderDomainEvent) {
            return new OrderEventResponse(
                    orderDomainEvent.eventId().toString(),
                    orderDomainEvent.orderId().toString(),
                    orderDomainEvent.eventType().name(),
                    orderDomainEvent.eventVersion(),
                    orderDomainEvent.correlationId(),
                    orderDomainEvent.causationId(),
                    orderDomainEvent.payload(),
                    orderDomainEvent.occurredAt().toString()
            );
        }
    }

    public record OrderSummaryResponse(String orderId, String customerUserId, String restaurantId, String idempotencyKey,
                                       String orderStatus, String paymentStatus, BigDecimal totalAmount, int lineItemCount,
                                       String lastEventType, String failureReason, String createdAt, String updatedAt) {
        private static OrderSummaryResponse from(OrderSummary orderSummary) {
            return new OrderSummaryResponse(
                    orderSummary.orderId().toString(),
                    orderSummary.customerUserId().toString(),
                    orderSummary.restaurantId().toString(),
                    orderSummary.idempotencyKey(),
                    orderSummary.orderStatus().name(),
                    orderSummary.paymentStatus().name(),
                    orderSummary.totalAmount(),
                    orderSummary.lineItemCount(),
                    orderSummary.lastEventType().name(),
                    orderSummary.failureReason(),
                    orderSummary.createdAt().toString(),
                    orderSummary.updatedAt().toString()
            );
        }
    }
}


