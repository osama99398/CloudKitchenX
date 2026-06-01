package org.dev.cloudkitchenx.delivery;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.delivery.infrastructure.persistence.SpringDataDeliveryAgentRepository;
import org.dev.cloudkitchenx.delivery.infrastructure.persistence.SpringDataDeliveryAssignmentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DeliveryServiceHttpIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SpringDataDeliveryAssignmentRepository deliveryAssignmentRepository;

    @Autowired
    private SpringDataDeliveryAgentRepository deliveryAgentRepository;

    @BeforeEach
    void resetData() {
        deliveryAssignmentRepository.deleteAll();
        deliveryAgentRepository.deleteAll();
    }

    @Test
    void shouldRegisterAssignProgressAndReleaseDeliveryAgent() throws Exception {
        HttpHeaders adminHeaders = forwardedHeaders(UUID.randomUUID().toString(), "PLATFORM_ADMIN", "delivery-http-admin");
        HttpHeaders partnerHeaders = forwardedHeaders(UUID.randomUUID().toString(), "DELIVERY_PARTNER", "delivery-http-partner");

        ResponseEntity<String> registerAgentResponse = restTemplate.exchange(
                baseUrl("/v1/delivery-agents"),
                HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "name", "Rider One",
                        "phone", "+1-555-0100"
                ), adminHeaders),
                String.class
        );

        assertThat(registerAgentResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode registerAgentBody = objectMapper.readTree(registerAgentResponse.getBody());
        assertThat(registerAgentBody.at("/data/currentStatus").asText()).isEqualTo("AVAILABLE");

        String orderId = UUID.randomUUID().toString();
        ResponseEntity<String> createAssignmentResponse = restTemplate.exchange(
                baseUrl("/v1/deliveries"),
                HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "orderId", orderId,
                        "estimatedDeliveryTime", "2030-01-01T10:15:30Z"
                ), adminHeaders),
                String.class
        );

        assertThat(createAssignmentResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode createAssignmentBody = objectMapper.readTree(createAssignmentResponse.getBody());
        String assignmentId = createAssignmentBody.at("/data/assignmentId").asText();
        assertThat(createAssignmentBody.at("/data/status").asText()).isEqualTo("AGENT_ASSIGNED");
        assertThat(createAssignmentBody.at("/data/agent/name").asText()).isEqualTo("Rider One");
        assertThat(createAssignmentBody.at("/data/agent/currentStatus").asText()).isEqualTo("ON_DELIVERY");

        ResponseEntity<String> fetchAssignmentResponse = restTemplate.exchange(
                baseUrl("/v1/deliveries/" + orderId),
                HttpMethod.GET,
                new HttpEntity<>(adminHeaders),
                String.class
        );

        assertThat(fetchAssignmentResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode fetchAssignmentBody = objectMapper.readTree(fetchAssignmentResponse.getBody());
        assertThat(fetchAssignmentBody.at("/data/assignmentId").asText()).isEqualTo(assignmentId);

        ResponseEntity<String> dispatchResponse = restTemplate.exchange(
                baseUrl("/v1/deliveries/" + assignmentId + "/status"),
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("status", "DISPATCHED"), partnerHeaders),
                String.class
        );
        assertThat(dispatchResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(dispatchResponse.getBody()).at("/data/status").asText()).isEqualTo("DISPATCHED");

        ResponseEntity<String> pickupResponse = restTemplate.exchange(
                baseUrl("/v1/deliveries/" + assignmentId + "/status"),
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("status", "PICKED_UP"), partnerHeaders),
                String.class
        );
        assertThat(pickupResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(pickupResponse.getBody()).at("/data/status").asText()).isEqualTo("PICKED_UP");

        ResponseEntity<String> deliveredResponse = restTemplate.exchange(
                baseUrl("/v1/deliveries/" + assignmentId + "/status"),
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("status", "DELIVERED"), partnerHeaders),
                String.class
        );
        assertThat(deliveredResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode deliveredBody = objectMapper.readTree(deliveredResponse.getBody());
        assertThat(deliveredBody.at("/data/status").asText()).isEqualTo("DELIVERED");
        assertThat(deliveredBody.at("/data/agent/currentStatus").asText()).isEqualTo("AVAILABLE");

        ResponseEntity<String> listAgentsResponse = restTemplate.exchange(
                baseUrl("/v1/delivery-agents"),
                HttpMethod.GET,
                new HttpEntity<>(adminHeaders),
                String.class
        );
        assertThat(listAgentsResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode listAgentsBody = objectMapper.readTree(listAgentsResponse.getBody());
        assertThat(listAgentsBody.at("/data/0/currentStatus").asText()).isEqualTo("AVAILABLE");
    }

    @Test
    void shouldCreatePendingAssignmentWhenNoAgentsAreAvailable() throws Exception {
        HttpHeaders adminHeaders = forwardedHeaders(UUID.randomUUID().toString(), "PLATFORM_ADMIN", "delivery-http-pending");

        ResponseEntity<String> createAssignmentResponse = restTemplate.exchange(
                baseUrl("/v1/deliveries"),
                HttpMethod.POST,
                new HttpEntity<>(Map.of("orderId", UUID.randomUUID().toString()), adminHeaders),
                String.class
        );

        assertThat(createAssignmentResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode createAssignmentBody = objectMapper.readTree(createAssignmentResponse.getBody());
        assertThat(createAssignmentBody.at("/data/status").asText()).isEqualTo("PENDING_ASSIGNMENT");
        assertThat(createAssignmentBody.at("/data/agent").isMissingNode() || createAssignmentBody.at("/data/agent").isNull()).isTrue();
    }

    private HttpHeaders forwardedHeaders(String userId, String role, String correlationId) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-User-Id", userId);
        headers.set("X-User-Role", role);
        headers.set("X-Correlation-Id", correlationId);
        return headers;
    }

    private String baseUrl(String path) {
        return "http://localhost:" + port + path;
    }
}

