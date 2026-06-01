package org.dev.cloudkitchenx.identity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
class IdentityServiceIntegrationTest {

    private static final String CORRELATION_HEADER = "X-Correlation-Id";

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void shouldRegisterLoginAndValidateToken() throws Exception {
        String email = "user-" + UUID.randomUUID() + "@example.com";
        ResponseEntity<String> registerResponse = post(
                "/v1/auth/register",
                Map.of(
                        "email", email,
                        "password", "Password123!",
                        "fullName", "Test User",
                        "role", "CUSTOMER"
                )
        );

        assertThat(registerResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(registerResponse.getHeaders().getFirst("X-Correlation-Id")).isNotBlank();

        JsonNode registerBody = objectMapper.readTree(registerResponse.getBody());
        assertThat(registerBody.path("data").path("email").asText()).isEqualTo(email.toLowerCase());
        assertThat(registerBody.path("data").path("newlyRegistered").asBoolean()).isTrue();
        String accessToken = registerBody.path("data").path("accessToken").asText();
        String userId = registerBody.path("data").path("userId").asText();
        assertThat(accessToken).isNotBlank();

        ResponseEntity<String> loginResponse = post(
                "/v1/auth/login",
                Map.of(
                        "email", email,
                        "password", "Password123!"
                )
        );

        assertThat(loginResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode loginBody = objectMapper.readTree(loginResponse.getBody());
        assertThat(loginBody.path("data").path("userId").asText()).isEqualTo(userId);
        assertThat(loginBody.path("data").path("newlyRegistered").asBoolean()).isFalse();

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        ResponseEntity<String> validateResponse = restTemplate.exchange(
                "http://localhost:" + port + "/v1/auth/validate",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                String.class
        );

        assertThat(validateResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode validateBody = objectMapper.readTree(validateResponse.getBody());
        assertThat(validateBody.path("data").path("userId").asText()).isEqualTo(userId);
        assertThat(validateBody.path("data").path("email").asText()).isEqualTo(email.toLowerCase());
        assertThat(validateBody.path("data").path("role").asText()).isEqualTo("CUSTOMER");
    }

    @Test
    void shouldPropagateIncomingCorrelationId() throws Exception {
        String correlationId = "corr-identity-service-test";
        String email = "correlation-" + UUID.randomUUID() + "@example.com";

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set(CORRELATION_HEADER, correlationId);

        ResponseEntity<String> response = restTemplate.postForEntity(
                "http://localhost:" + port + "/v1/auth/register",
                new HttpEntity<>(Map.of(
                        "email", email,
                        "password", "Password123!",
                        "fullName", "Correlation User",
                        "role", "CUSTOMER"
                ), headers),
                String.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getHeaders().getFirst(CORRELATION_HEADER)).isEqualTo(correlationId);

        JsonNode responseBody = objectMapper.readTree(response.getBody());
        assertThat(responseBody.path("correlationId").asText()).isEqualTo(correlationId);
        assertThat(responseBody.path("data").path("email").asText()).isEqualTo(email.toLowerCase());
    }

    private ResponseEntity<String> post(String path, Map<String, Object> body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return restTemplate.postForEntity(
                "http://localhost:" + port + path,
                new HttpEntity<>(body, headers),
                String.class
        );
    }
}

