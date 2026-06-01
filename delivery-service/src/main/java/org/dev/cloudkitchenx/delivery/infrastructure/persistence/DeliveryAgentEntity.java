package org.dev.cloudkitchenx.delivery.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.dev.cloudkitchenx.delivery.domain.DeliveryAgentStatus;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "delivery_agents", schema = "deliveries", indexes = {
        @Index(name = "idx_delivery_agents_status", columnList = "current_status")
})
public class DeliveryAgentEntity {

    @Id
    @Column(name = "agent_id", nullable = false, updatable = false)
    private UUID agentId;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "phone", nullable = false, length = 40)
    private String phone;

    @Enumerated(EnumType.STRING)
    @Column(name = "current_status", nullable = false, length = 32)
    private DeliveryAgentStatus currentStatus;

    @Column(name = "last_assigned_at")
    private Instant lastAssignedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected DeliveryAgentEntity() {
    }

    public static DeliveryAgentEntity create(UUID agentId,
                                             String name,
                                             String phone,
                                             DeliveryAgentStatus currentStatus,
                                             Instant createdAt) {
        DeliveryAgentEntity entity = new DeliveryAgentEntity();
        entity.setAgentId(agentId);
        entity.setName(name);
        entity.setPhone(phone);
        entity.setCurrentStatus(currentStatus);
        entity.setCreatedAt(createdAt);
        return entity;
    }

    public UUID getAgentId() {
        return agentId;
    }

    public void setAgentId(UUID agentId) {
        this.agentId = agentId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public DeliveryAgentStatus getCurrentStatus() {
        return currentStatus;
    }

    public void setCurrentStatus(DeliveryAgentStatus currentStatus) {
        this.currentStatus = currentStatus;
    }

    public Instant getLastAssignedAt() {
        return lastAssignedAt;
    }

    public void setLastAssignedAt(Instant lastAssignedAt) {
        this.lastAssignedAt = lastAssignedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Long getVersion() {
        return version;
    }
}

