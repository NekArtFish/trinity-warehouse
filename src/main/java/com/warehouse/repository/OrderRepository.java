package com.warehouse.repository;

import com.warehouse.domain.entity.Client;
import com.warehouse.domain.entity.Line;
import com.warehouse.domain.entity.Order;
import com.warehouse.domain.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {
    Optional<Order> findFirstByManagerAndClientAndLineAndStatus(User manager, Client client, Line line, String status);
    Optional<Order> findFirstByManagerAndStatusOrderByUpdatedAtDesc(User manager, String status);
    Optional<Order> findFirstByManagerAndStatusOrderByCreatedAtDesc(User manager, String status);
}
