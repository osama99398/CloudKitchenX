package org.dev.cloudkitchenx.order.application;

import org.dev.cloudkitchenx.order.domain.PlacedOrder;
import org.dev.cloudkitchenx.order.domain.PaymentSimulationMode;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class OrderSagaOrchestrator {

    private final OrderSagaExecutionService orderSagaExecutionService;

    public OrderSagaOrchestrator(OrderSagaExecutionService orderSagaExecutionService) {
        this.orderSagaExecutionService = orderSagaExecutionService;
    }

    public PlacedOrder placeOrder(UUID customerUserId,
                                  UUID restaurantId,
                                  String idempotencyKey,
                                  PaymentSimulationMode paymentSimulationMode,
                                  List<PlaceOrderLineCommand> orderLines) {
        return orderSagaExecutionService.placeOrder(customerUserId, restaurantId, idempotencyKey, paymentSimulationMode, orderLines);
    }

    public record PlaceOrderLineCommand(UUID menuItemId, int quantity) {
    }
}


