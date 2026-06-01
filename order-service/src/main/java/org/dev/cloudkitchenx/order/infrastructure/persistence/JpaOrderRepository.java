package org.dev.cloudkitchenx.order.infrastructure.persistence;

import org.dev.cloudkitchenx.order.domain.OrderRepository;
import org.dev.cloudkitchenx.order.domain.PlacedOrder;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaOrderRepository implements OrderRepository {

    private final SpringDataPlacedOrderRepository springDataPlacedOrderRepository;

    public JpaOrderRepository(SpringDataPlacedOrderRepository springDataPlacedOrderRepository) {
        this.springDataPlacedOrderRepository = springDataPlacedOrderRepository;
    }

    @Override
    public PlacedOrder save(PlacedOrder placedOrder) {
        PlacedOrderEntity entity = springDataPlacedOrderRepository.findById(placedOrder.orderId())
                .orElse(new PlacedOrderEntity());
        entity.setOrderId(placedOrder.orderId());
        entity.setCustomerUserId(placedOrder.customerUserId());
        entity.setRestaurantId(placedOrder.restaurantId());
        entity.setIdempotencyKey(placedOrder.idempotencyKey());
        entity.setStatus(placedOrder.status());
        entity.setPaymentId(placedOrder.paymentId());
        entity.setFailureReason(placedOrder.failureReason());
        entity.setTotalAmount(placedOrder.totalAmount());
        entity.setCreatedAt(placedOrder.createdAt());
        entity.setUpdatedAt(placedOrder.updatedAt());
        entity.setOrderLines(placedOrder.orderLines().stream().map(this::toEmbeddable).toList());
        return toDomain(springDataPlacedOrderRepository.save(entity));
    }

    @Override
    public Optional<PlacedOrder> findById(UUID orderId) {
        return springDataPlacedOrderRepository.findById(orderId).map(this::toDomain);
    }

    @Override
    public Optional<PlacedOrder> findByIdempotencyKey(String idempotencyKey) {
        return springDataPlacedOrderRepository.findByIdempotencyKey(idempotencyKey).map(this::toDomain);
    }

    private PlacedOrder toDomain(PlacedOrderEntity entity) {
        return new PlacedOrder(
                entity.getOrderId(),
                entity.getCustomerUserId(),
                entity.getRestaurantId(),
                entity.getIdempotencyKey(),
                entity.getStatus(),
                entity.getPaymentId(),
                entity.getFailureReason(),
                entity.getTotalAmount(),
                entity.getOrderLines().stream().map(this::toOrderLine).toList(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    private OrderLineEmbeddable toEmbeddable(PlacedOrder.OrderLine orderLine) {
        OrderLineEmbeddable embeddable = new OrderLineEmbeddable();
        embeddable.setMenuItemId(orderLine.menuItemId());
        embeddable.setItemName(orderLine.itemName());
        embeddable.setQuantity(orderLine.quantity());
        embeddable.setUnitPrice(orderLine.unitPrice());
        embeddable.setLineTotal(orderLine.lineTotal());
        return embeddable;
    }

    private PlacedOrder.OrderLine toOrderLine(OrderLineEmbeddable embeddable) {
        return new PlacedOrder.OrderLine(
                embeddable.getMenuItemId(),
                embeddable.getItemName(),
                embeddable.getQuantity(),
                embeddable.getUnitPrice(),
                embeddable.getLineTotal()
        );
    }
}

