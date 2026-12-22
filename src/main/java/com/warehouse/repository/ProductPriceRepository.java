package com.warehouse.repository;

import com.warehouse.domain.entity.Product;
import com.warehouse.domain.entity.ProductPrice;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface ProductPriceRepository extends JpaRepository<ProductPrice, Long> {
    Optional<ProductPrice> findByProductAndPriceType(Product product, String priceType);
    List<ProductPrice> findAllByProduct(Product product);
}
