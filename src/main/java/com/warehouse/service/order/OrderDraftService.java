package com.warehouse.service.order;

import com.warehouse.domain.entity.*;
import com.warehouse.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class OrderDraftService {

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final ProductPriceRepository productPriceRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final PriceCalculatorService priceCalculatorService;

    @Transactional
    public Order getOrCreateDraft(User manager, Client client, Line line) {
        return orderRepository.findFirstByManagerAndStatusOrderByUpdatedAtDesc(manager, "DRAFT")
                .orElseGet(() -> {
                    LocalDateTime now = LocalDateTime.now();
                    Order draft = Order.builder()
                            .manager(manager)
                            .client(client)
                            .line(line)
                            .priceType(client.getDefaultPriceType())
                            .discountPercent(client.getDiscountPercent())
                            .paymentType(client.getPaymentType())
                            .status("DRAFT")
                            .totalAmount(BigDecimal.ZERO)
                            .createdAt(now)
                            .updatedAt(now)
                            .build();
                    return orderRepository.save(draft);
                });
    }

    @Transactional
    public Order addOrUpdateItem(Order order, Product product, int quantity) {
        if (!"DRAFT".equals(order.getStatus())) {
            throw new IllegalStateException("Нельзя менять уже отправленный заказ");
        }
        if (quantity <= 0) {
            orderItemRepository.findByOrderAndProduct(order, product)
                    .ifPresent(orderItemRepository::delete);
            return recalculateTotal(order);
        }
        if (quantity > product.getStockQty()) {
            throw new IllegalArgumentException("Недостаточно товара на складе. Доступно: " + product.getStockQty());
        }

        ProductPrice basePriceEntity = productPriceRepository
                .findByProductAndPriceType(product, order.getPriceType())
                .orElseThrow(() -> new IllegalStateException("Не найдена цена " + order.getPriceType() + " для товара " + product.getRawName()));

        BigDecimal finalUnitPrice = priceCalculatorService.calculateFinalUnitPrice(
                basePriceEntity.getPrice(),
                order.getDiscountPercent(),
                order.getPaymentType()
        );

        OrderItem item = orderItemRepository.findByOrderAndProduct(order, product)
                .orElseGet(() -> OrderItem.builder()
                        .order(order)
                        .product(product)
                        .build());

        item.setQuantity(quantity);
        item.setPriceAtOrder(finalUnitPrice);
        orderItemRepository.save(item);

        return recalculateTotal(order);
    }

    @Transactional
    public Order submitOrder(Order order, String comment) {
        List<OrderItem> items = orderItemRepository.findAllByOrderOrderByIdAsc(order);
        if (items.isEmpty()) {
            throw new IllegalStateException("Нельзя отправить пустой заказ");
        }

        LocalDateTime now = LocalDateTime.now();
        order.setComment(comment);
        order.setStatus("SUBMITTED");
        order.setUpdatedAt(now);
        Order savedOrder = orderRepository.save(order);

        // Transactional Outbox: событие на отправку в Telegram сохраняется атомарно с заказом
        OutboxEvent event = OutboxEvent.builder()
                .eventType("ORDER_SUBMITTED")
                .payload("{\"orderId\":" + savedOrder.getId() + "}")
                .status("NEW")
                .retryCount(0)
                .createdAt(now)
                .build();
        outboxEventRepository.save(event);

        return savedOrder;
    }

    private Order recalculateTotal(Order order) {
        List<OrderItem> items = orderItemRepository.findAllByOrderOrderByIdAsc(order);
        BigDecimal total = items.stream()
                .map(i -> i.getPriceAtOrder().multiply(BigDecimal.valueOf(i.getQuantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        order.setTotalAmount(total);
        order.setUpdatedAt(LocalDateTime.now());
        return orderRepository.save(order);
    }
}
