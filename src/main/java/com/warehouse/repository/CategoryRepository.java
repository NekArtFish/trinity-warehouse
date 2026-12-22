package com.warehouse.repository;

import com.warehouse.domain.entity.Category;
import com.warehouse.domain.entity.Line;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface CategoryRepository extends JpaRepository<Category, Long> {
    Optional<Category> findByLineAndName(Line line, String name);
    List<Category> findAllByLineOrderBySortOrderAsc(Line line);
}
