package org.dev.cloudkitchenx.delivery.application;

import org.dev.cloudkitchenx.delivery.domain.DeliveryAgentStatus;
import org.dev.cloudkitchenx.delivery.domain.DeliveryStatus;
import org.dev.cloudkitchenx.delivery.infrastructure.persistence.DeliveryAgentEntity;
import org.dev.cloudkitchenx.delivery.infrastructure.persistence.DeliveryAssignmentEntity;
import org.dev.cloudkitchenx.delivery.infrastructure.persistence.SpringDataDeliveryAgentRepository;
import org.dev.cloudkitchenx.delivery.infrastructure.persistence.SpringDataDeliveryAssignmentRepository;
import org.dev.cloudkitchenx.shared.events.delivery.DeliveryAgentAssignedEvent;
import org.dev.cloudkitchenx.shared.events.delivery.OrderDeliveredEvent;
import org.dev.cloudkitchenx.shared.events.delivery.OrderDispatchedEvent;
import org.dev.cloudkitchenx.shared.events.delivery.OrderPickedUpEvent;
import org.dev.cloudkitchenx.shared.exception.DomainException;
import org.dev.cloudkitchenx.shared.web.CorrelationContext;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
@Transactional
public class DeliveryApplicationService {

    private static final Map<DeliveryStatus, List<DeliveryStatus>> ALLOWED_TRANSITIONS = Map.of(
            DeliveryStatus.PENDING_ASSIGNMENT, List.of(DeliveryStatus.AGENT_ASSIGNED, DeliveryStatus.FAILED),
            DeliveryStatus.AGENT_ASSIGNED, List.of(DeliveryStatus.DISPATCHED, DeliveryStatus.FAILED),
            DeliveryStatus.DISPATCHED, List.of(DeliveryStatus.PICKED_UP, DeliveryStatus.FAILED),
            DeliveryStatus.PICKED_UP, List.of(DeliveryStatus.DELIVERED, DeliveryStatus.FAILED)
    );

    private final SpringDataDeliveryAgentRepository deliveryAgentRepository;
    private final SpringDataDeliveryAssignmentRepository deliveryAssignmentRepository;
    private final DeliveryAgentAvailabilityService deliveryAgentAvailabilityService;
    private final DeliveryEventPublisher deliveryEventPublisher;

    public DeliveryApplicationService(SpringDataDeliveryAgentRepository deliveryAgentRepository,
                                      SpringDataDeliveryAssignmentRepository deliveryAssignmentRepository,
                                      DeliveryAgentAvailabilityService deliveryAgentAvailabilityService,
                                      DeliveryEventPublisher deliveryEventPublisher) {
        this.deliveryAgentRepository = deliveryAgentRepository;
        this.deliveryAssignmentRepository = deliveryAssignmentRepository;
        this.deliveryAgentAvailabilityService = deliveryAgentAvailabilityService;
        this.deliveryEventPublisher = deliveryEventPublisher;
    }

    public DeliveryAgentView registerAgent(String name, String phone) {
        DeliveryAgentEntity entity = DeliveryAgentEntity.create(
                UUID.randomUUID(),
                name,
                phone,
                DeliveryAgentStatus.AVAILABLE,
                Instant.now()
        );
        return toView(deliveryAgentRepository.save(entity));
    }

    @Transactional(readOnly = true)
    public List<DeliveryAgentView> listAgents() {
        return deliveryAgentRepository.findAllByOrderByCreatedAtAsc().stream()
                .map(this::toView)
                .toList();
    }

    public DeliveryAssignmentView createAssignment(UUID orderId, Instant estimatedDeliveryTime) {
        Optional<DeliveryAssignmentEntity> existing = deliveryAssignmentRepository.findByOrderId(orderId);
        if (existing.isPresent()) {
            return toView(existing.get());
        }

        Instant now = Instant.now();
        DeliveryAgentEntity assignedAgent = deliveryAgentAvailabilityService.selectAvailableAgent().orElse(null);
        if (assignedAgent != null) {
            assignedAgent.setCurrentStatus(DeliveryAgentStatus.ON_DELIVERY);
            assignedAgent.setLastAssignedAt(now);
            deliveryAgentRepository.save(assignedAgent);
        }

        DeliveryAssignmentEntity assignment = DeliveryAssignmentEntity.create(
                UUID.randomUUID(),
                orderId,
                assignedAgent != null ? assignedAgent.getAgentId() : null,
                assignedAgent != null ? DeliveryStatus.AGENT_ASSIGNED : DeliveryStatus.PENDING_ASSIGNMENT,
                estimatedDeliveryTime,
                assignedAgent != null ? now : null,
                now,
                now
        );

        DeliveryAssignmentEntity saved = deliveryAssignmentRepository.save(assignment);
        publishAgentAssigned(saved, assignedAgent);
        return toView(saved, assignedAgent);
    }

    @Transactional(readOnly = true)
    public DeliveryAssignmentView getAssignmentByOrderId(UUID orderId) {
        DeliveryAssignmentEntity entity = deliveryAssignmentRepository.findByOrderId(orderId)
                .orElseThrow(() -> new DomainException(
                        "DELIVERY_ASSIGNMENT_NOT_FOUND",
                        "Delivery assignment was not found for the order.",
                        HttpStatus.NOT_FOUND
                ));
        return toView(entity);
    }

    public DeliveryAssignmentView updateAssignmentStatus(UUID assignmentId, DeliveryStatus targetStatus, String failureReason) {
        DeliveryAssignmentEntity assignment = deliveryAssignmentRepository.findById(assignmentId)
                .orElseThrow(() -> new DomainException(
                        "DELIVERY_ASSIGNMENT_NOT_FOUND",
                        "Delivery assignment was not found.",
                        HttpStatus.NOT_FOUND
                ));

        if (assignment.getStatus() == targetStatus) {
            return toView(assignment);
        }

        validateTransition(assignment.getStatus(), targetStatus);

        Instant now = Instant.now();
        DeliveryAgentEntity assignedAgent = null;
        DeliveryStatus previousStatus = assignment.getStatus();

        if (targetStatus == DeliveryStatus.AGENT_ASSIGNED && assignment.getAgentId() == null) {
            assignedAgent = deliveryAgentAvailabilityService.selectAvailableAgent().orElseThrow(() -> new DomainException(
                    "DELIVERY_AGENT_UNAVAILABLE",
                    "No delivery agent is currently available for assignment.",
                    HttpStatus.CONFLICT
            ));
            assignedAgent.setCurrentStatus(DeliveryAgentStatus.ON_DELIVERY);
            assignedAgent.setLastAssignedAt(now);
            deliveryAgentRepository.save(assignedAgent);
            assignment.setAgentId(assignedAgent.getAgentId());
            assignment.setAssignedAt(now);
        }

        if (assignment.getAgentId() != null && assignedAgent == null) {
            assignedAgent = deliveryAgentRepository.findById(assignment.getAgentId()).orElse(null);
        }

        if (targetStatus == DeliveryStatus.FAILED && (failureReason == null || failureReason.isBlank())) {
            throw new DomainException(
                    "DELIVERY_FAILURE_REASON_REQUIRED",
                    "A failure reason is required when marking a delivery as failed.",
                    HttpStatus.BAD_REQUEST
            );
        }

        assignment.setStatus(targetStatus);
        assignment.setUpdatedAt(now);

        switch (targetStatus) {
            case AGENT_ASSIGNED -> {
                if (assignment.getAssignedAt() == null) {
                    assignment.setAssignedAt(now);
                }
            }
            case DISPATCHED -> assignment.setDispatchedAt(now);
            case PICKED_UP -> assignment.setPickedUpAt(now);
            case DELIVERED -> {
                assignment.setDeliveredAt(now);
                assignment.setFailureReason(null);
                releaseAgent(assignment.getAgentId());
                assignedAgent = assignment.getAgentId() != null
                        ? deliveryAgentRepository.findById(assignment.getAgentId()).orElse(null)
                        : null;
            }
            case FAILED -> {
                assignment.setFailedAt(now);
                assignment.setFailureReason(failureReason);
                releaseAgent(assignment.getAgentId());
                assignedAgent = assignment.getAgentId() != null
                        ? deliveryAgentRepository.findById(assignment.getAgentId()).orElse(null)
                        : null;
            }
            default -> {
            }
        }

        DeliveryAssignmentEntity saved = deliveryAssignmentRepository.save(assignment);
        publishLifecycleEvent(saved, assignedAgent, previousStatus, targetStatus);
        return toView(saved, assignedAgent);
    }

    private void validateTransition(DeliveryStatus currentStatus, DeliveryStatus targetStatus) {
        List<DeliveryStatus> allowedTargets = ALLOWED_TRANSITIONS.get(currentStatus);
        if (allowedTargets == null || !allowedTargets.contains(targetStatus)) {
            throw new DomainException(
                    "DELIVERY_INVALID_STATUS_TRANSITION",
                    "Delivery cannot transition from " + currentStatus + " to " + targetStatus + ".",
                    HttpStatus.CONFLICT
            );
        }
    }

    private void releaseAgent(UUID agentId) {
        if (agentId == null) {
            return;
        }
        deliveryAgentRepository.findById(agentId).ifPresent(agent -> {
            agent.setCurrentStatus(DeliveryAgentStatus.AVAILABLE);
            deliveryAgentRepository.save(agent);
        });
    }

    private DeliveryAssignmentView toView(DeliveryAssignmentEntity entity) {
        DeliveryAgentEntity agent = entity.getAgentId() == null
                ? null
                : deliveryAgentRepository.findById(entity.getAgentId()).orElse(null);
        return toView(entity, agent);
    }

    private void publishAgentAssigned(DeliveryAssignmentEntity assignment, DeliveryAgentEntity assignedAgent) {
        if (assignedAgent == null || assignment.getAssignedAt() == null) {
            return;
        }
        deliveryEventPublisher.publishAgentAssigned(new DeliveryAgentAssignedEvent(
                assignment.getAssignmentId(),
                assignment.getOrderId(),
                assignedAgent.getAgentId(),
                assignedAgent.getName(),
                assignedAgent.getPhone(),
                assignment.getEstimatedDeliveryTime(),
                assignment.getAssignedAt(),
                CorrelationContext.current()
        ));
    }

    private void publishLifecycleEvent(DeliveryAssignmentEntity assignment,
                                       DeliveryAgentEntity assignedAgent,
                                       DeliveryStatus previousStatus,
                                       DeliveryStatus targetStatus) {
        if (previousStatus == targetStatus) {
            return;
        }

        UUID agentId = assignedAgent != null ? assignedAgent.getAgentId() : assignment.getAgentId();
        if (targetStatus == DeliveryStatus.AGENT_ASSIGNED && agentId != null) {
            publishAgentAssigned(assignment, assignedAgent);
            return;
        }
        if (agentId == null) {
            return;
        }

        String correlationId = CorrelationContext.current();
        switch (targetStatus) {
            case DISPATCHED -> {
                if (assignment.getDispatchedAt() != null) {
                    deliveryEventPublisher.publishOrderDispatched(new OrderDispatchedEvent(
                            assignment.getAssignmentId(),
                            assignment.getOrderId(),
                            agentId,
                            assignment.getDispatchedAt(),
                            correlationId
                    ));
                }
            }
            case PICKED_UP -> {
                if (assignment.getPickedUpAt() != null) {
                    deliveryEventPublisher.publishOrderPickedUp(new OrderPickedUpEvent(
                            assignment.getAssignmentId(),
                            assignment.getOrderId(),
                            agentId,
                            assignment.getPickedUpAt(),
                            correlationId
                    ));
                }
            }
            case DELIVERED -> {
                if (assignment.getDeliveredAt() != null) {
                    deliveryEventPublisher.publishOrderDelivered(new OrderDeliveredEvent(
                            assignment.getAssignmentId(),
                            assignment.getOrderId(),
                            agentId,
                            assignment.getDeliveredAt(),
                            correlationId
                    ));
                }
            }
            default -> {
            }
        }
    }

    private DeliveryAssignmentView toView(DeliveryAssignmentEntity entity, DeliveryAgentEntity agent) {
        DeliveryAgentSummary agentSummary = agent == null ? null : new DeliveryAgentSummary(
                agent.getAgentId().toString(),
                agent.getName(),
                agent.getPhone(),
                agent.getCurrentStatus(),
                agent.getLastAssignedAt(),
                agent.getCreatedAt()
        );
        return new DeliveryAssignmentView(
                entity.getAssignmentId().toString(),
                entity.getOrderId().toString(),
                entity.getStatus(),
                entity.getEstimatedDeliveryTime(),
                entity.getAssignedAt(),
                entity.getDispatchedAt(),
                entity.getPickedUpAt(),
                entity.getDeliveredAt(),
                entity.getFailedAt(),
                entity.getFailureReason(),
                agentSummary,
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    private DeliveryAgentView toView(DeliveryAgentEntity entity) {
        return new DeliveryAgentView(
                entity.getAgentId().toString(),
                entity.getName(),
                entity.getPhone(),
                entity.getCurrentStatus(),
                entity.getLastAssignedAt(),
                entity.getCreatedAt()
        );
    }

    public record DeliveryAgentView(
            String agentId,
            String name,
            String phone,
            DeliveryAgentStatus currentStatus,
            Instant lastAssignedAt,
            Instant createdAt
    ) {
    }

    public record DeliveryAgentSummary(
            String agentId,
            String name,
            String phone,
            DeliveryAgentStatus currentStatus,
            Instant lastAssignedAt,
            Instant createdAt
    ) {
    }

    public record DeliveryAssignmentView(
            String assignmentId,
            String orderId,
            DeliveryStatus status,
            Instant estimatedDeliveryTime,
            Instant assignedAt,
            Instant dispatchedAt,
            Instant pickedUpAt,
            Instant deliveredAt,
            Instant failedAt,
            String failureReason,
            DeliveryAgentSummary agent,
            Instant createdAt,
            Instant updatedAt
    ) {
    }
}

