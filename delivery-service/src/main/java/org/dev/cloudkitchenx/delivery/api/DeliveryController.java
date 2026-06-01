package org.dev.cloudkitchenx.delivery.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.dev.cloudkitchenx.delivery.application.DeliveryApplicationService;
import org.dev.cloudkitchenx.delivery.domain.DeliveryStatus;
import org.dev.cloudkitchenx.delivery.security.DeliveryAccessGuard;
import org.dev.cloudkitchenx.shared.api.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1")
public class DeliveryController {

    private final DeliveryApplicationService deliveryApplicationService;
    private final DeliveryAccessGuard deliveryAccessGuard;

    public DeliveryController(DeliveryApplicationService deliveryApplicationService,
                              DeliveryAccessGuard deliveryAccessGuard) {
        this.deliveryApplicationService = deliveryApplicationService;
        this.deliveryAccessGuard = deliveryAccessGuard;
    }

    @PostMapping("/delivery-agents")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DeliveryAgentResponse> registerAgent(@Valid @RequestBody RegisterDeliveryAgentRequest request) {
        deliveryAccessGuard.assertPlatformAdmin();
        return ApiResponse.success(DeliveryAgentResponse.from(
                deliveryApplicationService.registerAgent(request.name(), request.phone())
        ));
    }

    @GetMapping("/delivery-agents")
    public ApiResponse<List<DeliveryAgentResponse>> listAgents() {
        deliveryAccessGuard.assertDeliveryOperator();
        return ApiResponse.success(deliveryApplicationService.listAgents().stream()
                .map(DeliveryAgentResponse::from)
                .toList());
    }

    @PostMapping("/deliveries")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DeliveryAssignmentResponse> createAssignment(@Valid @RequestBody CreateDeliveryAssignmentRequest request) {
        deliveryAccessGuard.assertPlatformAdmin();
        return ApiResponse.success(DeliveryAssignmentResponse.from(
                deliveryApplicationService.createAssignment(request.orderId(), request.estimatedDeliveryTime())
        ));
    }

    @GetMapping("/deliveries/{orderId}")
    public ApiResponse<DeliveryAssignmentResponse> getAssignment(@PathVariable UUID orderId) {
        deliveryAccessGuard.assertDeliveryOperator();
        return ApiResponse.success(DeliveryAssignmentResponse.from(
                deliveryApplicationService.getAssignmentByOrderId(orderId)
        ));
    }

    @PutMapping("/deliveries/{assignmentId}/status")
    public ApiResponse<DeliveryAssignmentResponse> updateAssignmentStatus(@PathVariable UUID assignmentId,
                                                                          @Valid @RequestBody UpdateDeliveryStatusRequest request) {
        deliveryAccessGuard.assertDeliveryOperator();
        return ApiResponse.success(DeliveryAssignmentResponse.from(
                deliveryApplicationService.updateAssignmentStatus(assignmentId, request.status(), request.failureReason())
        ));
    }

    public record RegisterDeliveryAgentRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Pattern(regexp = "^[0-9+\\-() ]{7,40}$") String phone
    ) {
    }

    public record CreateDeliveryAssignmentRequest(
            @NotNull UUID orderId,
            Instant estimatedDeliveryTime
    ) {
    }

    public record UpdateDeliveryStatusRequest(
            @NotNull DeliveryStatus status,
            @Size(max = 240) String failureReason
    ) {
    }

    public record DeliveryAgentResponse(
            String agentId,
            String name,
            String phone,
            String currentStatus,
            String lastAssignedAt,
            String createdAt
    ) {
        private static DeliveryAgentResponse from(DeliveryApplicationService.DeliveryAgentView view) {
            return new DeliveryAgentResponse(
                    view.agentId(),
                    view.name(),
                    view.phone(),
                    view.currentStatus().name(),
                    view.lastAssignedAt() == null ? null : view.lastAssignedAt().toString(),
                    view.createdAt().toString()
            );
        }
    }

    public record DeliveryAgentSummaryResponse(
            String agentId,
            String name,
            String phone,
            String currentStatus,
            String lastAssignedAt,
            String createdAt
    ) {
        private static DeliveryAgentSummaryResponse from(DeliveryApplicationService.DeliveryAgentSummary summary) {
            if (summary == null) {
                return null;
            }
            return new DeliveryAgentSummaryResponse(
                    summary.agentId(),
                    summary.name(),
                    summary.phone(),
                    summary.currentStatus().name(),
                    summary.lastAssignedAt() == null ? null : summary.lastAssignedAt().toString(),
                    summary.createdAt().toString()
            );
        }
    }

    public record DeliveryAssignmentResponse(
            String assignmentId,
            String orderId,
            String status,
            String estimatedDeliveryTime,
            String assignedAt,
            String dispatchedAt,
            String pickedUpAt,
            String deliveredAt,
            String failedAt,
            String failureReason,
            DeliveryAgentSummaryResponse agent,
            String createdAt,
            String updatedAt
    ) {
        private static DeliveryAssignmentResponse from(DeliveryApplicationService.DeliveryAssignmentView view) {
            return new DeliveryAssignmentResponse(
                    view.assignmentId(),
                    view.orderId(),
                    view.status().name(),
                    view.estimatedDeliveryTime() == null ? null : view.estimatedDeliveryTime().toString(),
                    view.assignedAt() == null ? null : view.assignedAt().toString(),
                    view.dispatchedAt() == null ? null : view.dispatchedAt().toString(),
                    view.pickedUpAt() == null ? null : view.pickedUpAt().toString(),
                    view.deliveredAt() == null ? null : view.deliveredAt().toString(),
                    view.failedAt() == null ? null : view.failedAt().toString(),
                    view.failureReason(),
                    DeliveryAgentSummaryResponse.from(view.agent()),
                    view.createdAt().toString(),
                    view.updatedAt().toString()
            );
        }
    }
}

