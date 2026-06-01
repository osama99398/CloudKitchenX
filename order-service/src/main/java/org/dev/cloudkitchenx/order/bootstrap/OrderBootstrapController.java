package org.dev.cloudkitchenx.order.bootstrap;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;

@RestController
public class OrderBootstrapController {

    @GetMapping("/internal/bootstrap")
    public BootstrapResponse bootstrap() {
        return new BootstrapResponse(
                "order-service",
                "phase-15-delivery-integrated",
                8084,
                Arrays.asList("PAYMENT_REQUESTED", "INVENTORY_RESERVATION_REQUESTED", "ORDER_CONFIRMED"),
                Arrays.asList(
                        "PAYMENT_COMPLETED",
                        "PAYMENT_FAILED",
                        "INVENTORY_RESERVED",
                        "INVENTORY_RESERVATION_FAILED",
                        "AGENT_ASSIGNED",
                        "ORDER_DISPATCHED",
                        "ORDER_PICKED_UP",
                        "ORDER_DELIVERED"
                )
        );
    }

    public record BootstrapResponse(
            String service,
            String status,
            int port,
            List<String> outboundEvents,
            List<String> inboundEvents
    ) {
    }
}


