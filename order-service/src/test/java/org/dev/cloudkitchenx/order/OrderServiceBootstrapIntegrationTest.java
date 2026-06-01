package org.dev.cloudkitchenx.order;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.util.Arrays;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OrderServiceBootstrapIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void shouldExposeBootstrapEndpoint() {
        Map<?, ?> response = restTemplate.getForObject("http://localhost:" + port + "/internal/bootstrap", Map.class);

        assertThat(response).isNotNull();
        assertThat(response.get("service")).isEqualTo("order-service");
        assertThat(response.get("status")).isEqualTo("phase-15-delivery-integrated");
        assertThat(response.get("port")).isEqualTo(8084);
        assertThat(response.get("outboundEvents")).isEqualTo(Arrays.asList("PAYMENT_REQUESTED", "INVENTORY_RESERVATION_REQUESTED", "ORDER_CONFIRMED"));
        assertThat(response.get("inboundEvents")).isEqualTo(Arrays.asList(
                "PAYMENT_COMPLETED",
                "PAYMENT_FAILED",
                "INVENTORY_RESERVED",
                "INVENTORY_RESERVATION_FAILED",
                "AGENT_ASSIGNED",
                "ORDER_DISPATCHED",
                "ORDER_PICKED_UP",
                "ORDER_DELIVERED"
        ));
    }
}


