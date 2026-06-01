package org.dev.cloudkitchenx.order.application;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
public class OrderMetrics {

    private final Counter ordersPlaced;
    private final Counter ordersFailed;

    public OrderMetrics(MeterRegistry meterRegistry) {
        this.ordersPlaced = Counter.builder("cloudkitchenx_orders_placed_total")
                .description("Total number of successfully placed orders")
                .register(meterRegistry);
        this.ordersFailed = Counter.builder("cloudkitchenx_orders_failed_total")
                .description("Total number of failed or compensated orders")
                .register(meterRegistry);
    }

    public void incrementOrdersPlaced() {
        ordersPlaced.increment();
    }

    public void incrementOrdersFailed() {
        ordersFailed.increment();
    }
}

