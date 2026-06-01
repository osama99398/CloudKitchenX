package org.dev.cloudkitchenx.delivery.application;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import org.dev.cloudkitchenx.delivery.infrastructure.persistence.DeliveryAgentEntity;
import org.dev.cloudkitchenx.delivery.infrastructure.persistence.SpringDataDeliveryAgentRepository;
import org.dev.cloudkitchenx.delivery.domain.DeliveryAgentStatus;
import org.dev.cloudkitchenx.shared.exception.DomainException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.Optional;

@Service
public class DeliveryAgentAvailabilityService {

    private final SpringDataDeliveryAgentRepository deliveryAgentRepository;

    public DeliveryAgentAvailabilityService(SpringDataDeliveryAgentRepository deliveryAgentRepository) {
        this.deliveryAgentRepository = deliveryAgentRepository;
    }

    @CircuitBreaker(name = "delivery-agent-availability", fallbackMethod = "selectAvailableAgentFallback")
    @Transactional(readOnly = true)
    public Optional<DeliveryAgentEntity> selectAvailableAgent() {
        return deliveryAgentRepository.findAllByCurrentStatus(DeliveryAgentStatus.AVAILABLE).stream()
                .sorted(Comparator
                        .comparing(DeliveryAgentEntity::getLastAssignedAt,
                                Comparator.nullsFirst(Comparator.naturalOrder()))
                        .thenComparing(DeliveryAgentEntity::getCreatedAt))
                .findFirst();
    }

    @SuppressWarnings("unused")
    private Optional<DeliveryAgentEntity> selectAvailableAgentFallback(Throwable throwable) {
        if (throwable instanceof CallNotPermittedException) {
            throw new DomainException(
                    "DELIVERY_AGENT_AVAILABILITY_UNAVAILABLE",
                    "Delivery agent availability is temporarily unavailable because the circuit breaker is open.",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        }
        if (throwable instanceof DomainException domainException) {
            throw domainException;
        }
        throw new DomainException(
                "DELIVERY_AGENT_AVAILABILITY_FAILED",
                "Delivery agent availability could not be evaluated due to an unexpected error.",
                HttpStatus.SERVICE_UNAVAILABLE
        );
    }
}

