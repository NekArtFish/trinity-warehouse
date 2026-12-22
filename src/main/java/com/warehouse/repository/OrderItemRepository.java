package com.warehouse.repository;

import com.warehouse.domain.entity.Order;
import com.warehouse.domain.entity.OrderItem;
import com.warehouse.domain.entity.Product;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {
    List<OrderItem> findAllByOrder(Order order);
    List<OrderItem> findAllByOrderOrderByIdAsc(Order order);
    Optional<OrderItem> findByOrderAndProduct(Order order, Product product);
}
