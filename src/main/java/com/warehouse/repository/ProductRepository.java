package com.warehouse.repository;

import com.warehouse.domain.entity.Line;
import com.warehouse.domain.entity.Product;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {

    Optional<Product> findByLineAndRawName(Line line, String rawName);

    List<Product> findTop15ByLineAndIsActiveTrueAndNormalizedNameContaining(Line line, String query);

    @Modifying
    @Query("UPDATE Product p SET p.stockQty = 0, p.isActive = false WHERE p.line = :line")
    void resetStockAndDeactivateByLine(@Param("line") Line line);
}
