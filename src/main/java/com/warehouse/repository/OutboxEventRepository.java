package com.warehouse.repository;

import com.warehouse.domain.entity.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {
    List<OutboxEvent> findTop10ByStatusInOrderByCreatedAtAsc(List<String> statuses);
}
