package com.warehouse.service.importer;

import com.warehouse.domain.entity.*;
import com.warehouse.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class PriceImportService {

    private final PriceListParser parser;
    private final LineRepository lineRepository;
    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final ProductPriceRepository productPriceRepository;

    @Transactional
    public ImportSummary importExcel(InputStream inputStream, String filename) {
        ParsedPriceList parsed = parser.parse(inputStream, filename);

        Line line = lineRepository.findByCode(parsed.lineCode())
                .orElseThrow(() -> new IllegalStateException("Линия не найдена в БД: " + parsed.lineCode()));

        // Сбрасываем старые остатки линии перед заливкой свежего файла
        productRepository.resetStockAndDeactivateByLine(line);

        int importedCount = 0;
        LocalDateTime now = LocalDateTime.now();

        for (ParsedPriceList.ParsedCategory parsedCat : parsed.categories()) {
            Category category = categoryRepository.findByLineAndName(line, parsedCat.name())
                    .orElseGet(() -> Category.builder()
                            .line(line)
                            .name(parsedCat.name())
                            .sortOrder(parsedCat.sortOrder())
                            .build());
            category.setSortOrder(parsedCat.sortOrder());
            category = categoryRepository.save(category);
            final Category savedCategory = category;


            for (ParsedPriceList.ParsedProduct parsedProd : parsedCat.products()) {
                Product product = productRepository.findByLineAndRawName(line, parsedProd.rawName())
                        .orElseGet(() -> Product.builder()
                                .line(line)
                                .category(savedCategory)
                                .rawName(parsedProd.rawName())
                                .normalizedName(parsedProd.normalizedName())
                                .packSize(1)
                                .build());

                product.setCategory(category);
                product.setNormalizedName(parsedProd.normalizedName());
                product.setStockQty(parsedProd.stockQty());
                product.setIsActive(true);
                product.setUpdatedAt(now);
                product = productRepository.save(product);

                final Product savedProduct = product;
                ProductPrice price = productPriceRepository
                        .findByProductAndPriceType(savedProduct, parsed.priceType())
                        .orElseGet(() -> ProductPrice.builder()
                                .product(savedProduct)
                                .priceType(parsed.priceType())
                                .build());

                price.setPrice(parsedProd.price());
                productPriceRepository.save(price);
                importedCount++;
            }
        }

        log.info("Импорт прайса '{}' завершён: линия={}, тип={}, позиций={}",
                filename, parsed.lineCode(), parsed.priceType(), importedCount);

        return new ImportSummary(line.getName(), parsed.priceType(), parsed.categories().size(), importedCount);
    }

    public record ImportSummary(String lineName, String priceType, int categoriesCount, int productsCount) {}
}
