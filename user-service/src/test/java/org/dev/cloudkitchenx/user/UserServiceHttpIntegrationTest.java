package org.dev.cloudkitchenx.user;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dev.cloudkitchenx.shared.identity.PlatformRole;
import org.dev.cloudkitchenx.user.domain.UserProfile;
import org.dev.cloudkitchenx.user.domain.UserProfileRepository;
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

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class UserServiceHttpIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserProfileRepository userProfileRepository;

    private UUID userId;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        userProfileRepository.save(new UserProfile(
                userId,
                "profile-" + userId + "@example.com",
                "Profile Owner",
                PlatformRole.CUSTOMER,
                List.of(),
                Instant.parse("2026-05-30T10:15:30Z")
        ));
    }

    @Test
    void shouldAllowSelfProfileLookupAndAddressManagement() throws Exception {
        ResponseEntity<String> addAddressResponse = restTemplate.exchange(
                baseUrl("/v1/users/" + userId + "/addresses"),
                HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "label", "Home",
                        "line1", "221B Baker Street",
                        "city", "London",
                        "state", "Greater London",
                        "postalCode", "NW1",
                        "country", "UK"
                ), forwardedHeaders(userId, PlatformRole.CUSTOMER)),
                String.class
        );

        assertThat(addAddressResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode addAddressBody = objectMapper.readTree(addAddressResponse.getBody());
        assertThat(addAddressBody.at("/data/addresses/0/label").asText()).isEqualTo("Home");

        ResponseEntity<String> getProfileResponse = restTemplate.exchange(
                baseUrl("/v1/users/" + userId),
                HttpMethod.GET,
                new HttpEntity<>(forwardedHeaders(userId, PlatformRole.CUSTOMER)),
                String.class
        );

        assertThat(getProfileResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode profileBody = objectMapper.readTree(getProfileResponse.getBody());
        assertThat(profileBody.at("/data/userId").asText()).isEqualTo(userId.toString());
        assertThat(profileBody.at("/data/fullName").asText()).isEqualTo("Profile Owner");
        assertThat(profileBody.at("/data/addresses/0/line1").asText()).isEqualTo("221B Baker Street");

        ResponseEntity<String> getAddressesResponse = restTemplate.exchange(
                baseUrl("/v1/users/" + userId + "/addresses"),
                HttpMethod.GET,
                new HttpEntity<>(forwardedHeaders(userId, PlatformRole.CUSTOMER)),
                String.class
        );

        assertThat(getAddressesResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode addressesBody = objectMapper.readTree(getAddressesResponse.getBody());
        assertThat(addressesBody.at("/data/0/city").asText()).isEqualTo("London");
    }

    @Test
    void shouldRejectAccessToAnotherUsersProfileUnlessPlatformAdmin() throws Exception {
        UUID otherUserId = UUID.randomUUID();

        ResponseEntity<String> forbiddenResponse = restTemplate.exchange(
                baseUrl("/v1/users/" + userId),
                HttpMethod.GET,
                new HttpEntity<>(forwardedHeaders(otherUserId, PlatformRole.CUSTOMER)),
                String.class
        );

        assertThat(forbiddenResponse.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        JsonNode forbiddenBody = objectMapper.readTree(forbiddenResponse.getBody());
        assertThat(forbiddenBody.path("code").asText()).isEqualTo("USER_ACCESS_FORBIDDEN");

        ResponseEntity<String> adminResponse = restTemplate.exchange(
                baseUrl("/v1/users/" + userId),
                HttpMethod.GET,
                new HttpEntity<>(forwardedHeaders(otherUserId, PlatformRole.PLATFORM_ADMIN)),
                String.class
        );

        assertThat(adminResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private HttpHeaders forwardedHeaders(UUID forwardedUserId, PlatformRole role) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-User-Id", forwardedUserId.toString());
        headers.set("X-User-Role", role.name());
        headers.set("X-Correlation-Id", "user-service-http-test");
        return headers;
    }

    private String baseUrl(String path) {
        return "http://localhost:" + port + path;
    }
}

