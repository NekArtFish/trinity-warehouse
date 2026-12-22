package com.warehouse;

import com.warehouse.repository.CategoryRepository;
import com.warehouse.repository.LineRepository;
import com.warehouse.repository.ProductPriceRepository;
import com.warehouse.repository.ProductRepository;
import com.warehouse.service.importer.PriceImportService;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class PriceImportIntegrationTest {

    @Autowired
    private PriceImportService priceImportService;

    @Autowired
    private LineRepository lineRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ProductPriceRepository productPriceRepository;

    @Test
    void shouldGenerateAndImportRealPricesIntoPostgres() throws Exception {
        Path pricesDir = Paths.get("src/test/resources/prices");
        Files.createDirectories(pricesDir);

        // 1. Прайс S 1 линия (реальные позиции из твоего файла)
        Path f1 = pricesDir.resolve("Прайс S 1 линия.xlsx");
        createExcel(f1, "S", List.of(
                new Object[]{"10000 MAX PRO", null, null},
                new Object[]{"ЭНУ Plonq MAX PRO (до 10 000 затяжек) вкус АНАНАС КОКОС", 1685.0, 8},
                new Object[]{"ЭНУ Plonq MAX PRO (до 10 000 затяжек) вкус АРБУЗ", 1685.0, 22},
                new Object[]{"10000 Instabar", null, null},
                new Object[]{"ЭНУ Instabar by Plonq вкус: МЕНТОЛ ( 10000 затяжек)", 1680.0, 158},
                new Object[]{"18000 Prime Pro", null, null},
                new Object[]{"Эну PLONQ Prime Pro (до 18000 затяжек) вкус: АНАНАС", 1923.4, 22},
                new Object[]{"Жевательный табак", null, null},
                new Object[]{"STELS жевательный табак Колд Драй КЛАССИК", 380.0, 202},
                new Object[]{"Катриджи", null, null},
                new Object[]{"Флонк FLONQ Ultra", null, null}
        ));

        // 2. Прайс S 2 линия РЕ
        Path f2 = pricesDir.resolve("Прайс S 2 линия.xlsx");
        createExcel(f2, "S", List.of(
                new Object[]{"10000 MAX PRO РЕ", null, null},
                new Object[]{"ЭНУ Plonq MAX PRO (до 10 000 затяжек) вкус АНАНАС КОКОС РЕ", 1217.0, 84},
                new Object[]{"ЭНУ Plonq MAX PRO (до 10 000 затяжек) вкус АРБУЗ РЕ", 1217.0, 23},
                new Object[]{"Жидкость для ЭСДН Plong 30 мл РЕ", null, null},
                new Object[]{"Жидкость для ЭСДН Plonq 30 мл вкус: АРБУЗ РЕ", 500.0, 2},
                new Object[]{"Жидкость для ЭСДН Plonq 30 мл вкус: ВИШНЯ ПЕРСИК РЕ", 500.0, 10},
                new Object[]{"meta pod 8мл", null, null},
                new Object[]{"PLONQ META POD, 8мл, 0.85 Ом АБРИКОС МАНГО ПЕРСИК РЕ", 406.3, 2}
        ));

        // 3. Прайс SR 2 линия РЕ
        Path f3 = pricesDir.resolve("Прайс SR 2 линия.xlsx");
        createExcel(f3, "SR", List.of(
                new Object[]{"10000 MAX PRO РЕ", null, null},
                new Object[]{"ЭНУ Plonq MAX PRO (до 10 000 затяжек) вкус АНАНАС КОКОС РЕ", 1185.0, 84},
                new Object[]{"ЭНУ Plonq MAX PRO (до 10 000 затяжек) вкус АРБУЗ РЕ", 1185.0, 23},
                new Object[]{"Жидкость для ЭСДН Plong 30 мл РЕ", null, null},
                new Object[]{"Жидкость для ЭСДН Plonq 30 мл вкус: АРБУЗ РЕ", 487.0, 2},
                new Object[]{"Жидкость для ЭСДН Plonq 30 мл вкус: ВИШНЯ ПЕРСИК РЕ", 487.0, 10},
                new Object[]{"meta pod 8мл", null, null},
                new Object[]{"PLONQ META POD, 8мл, 0.85 Ом АБРИКОС МАНГО ПЕРСИК РЕ", 395.0, 2}
        ));

        // 4. Прайс XL 2 линия РЕ
        Path f4 = pricesDir.resolve("Прайс XL 2 линия.xlsx");
        createExcel(f4, "XL", List.of(
                new Object[]{"10000 MAX PRO РЕ", null, null},
                new Object[]{"ЭНУ Plonq MAX PRO (до 10 000 затяжек) вкус АНАНАС КОКОС РЕ", 1156.15, 84},
                new Object[]{"ЭНУ Plonq MAX PRO (до 10 000 затяжек) вкус АРБУЗ РЕ", 1156.15, 23},
                new Object[]{"Жидкость для ЭСДН Plong 30 мл РЕ", null, null},
                new Object[]{"Жидкость для ЭСДН Plonq 30 мл вкус: АРБУЗ РЕ", 475.0, 2},
                new Object[]{"Жидкость для ЭСДН Plonq 30 мл вкус: ВИШНЯ ПЕРСИК РЕ", 475.0, 10},
                new Object[]{"meta pod 8мл", null, null},
                new Object[]{"PLONQ META POD, 8мл, 0.85 Ом АБРИКОС МАНГО ПЕРСИК РЕ", 386.0, 2}
        ));

        for (Path file : List.of(f1, f2, f3, f4)) {
            try (FileInputStream fis = new FileInputStream(file.toFile())) {
                var summary = priceImportService.importExcel(fis, file.getFileName().toString());
                System.out.println("✅ ИМПОРТ: " + file.getFileName()
                        + " -> Линия: " + summary.lineName()
                        + " | Тип цены: " + summary.priceType()
                        + " | Категорий: " + summary.categoriesCount()
                        + " | Товаров: " + summary.productsCount());
            }
        }

        System.out.println("📊 ИТОГО В БАЗЕ PostgreSQL:");
        System.out.println("   - Линий: " + lineRepository.count());
        System.out.println("   - Категорий: " + categoryRepository.count());
        System.out.println("   - Уникальных товаров: " + productRepository.count());
        System.out.println("   - Записей цен (S + SR + XL): " + productPriceRepository.count());

        assertThat(productRepository.count()).isEqualTo(10);
        assertThat(productPriceRepository.count()).isEqualTo(20);
    }

    private void createExcel(Path path, String priceHeader, List<Object[]> rows) throws Exception {
        try (Workbook wb = new XSSFWorkbook(); FileOutputStream fos = new FileOutputStream(path.toFile())) {
            Sheet sheet = wb.createSheet("Прайс лист");
            sheet.createRow(1).createCell(0).setCellValue("Прайс лист");
            Row header = sheet.createRow(3);
            header.createCell(0).setCellValue("Наименование");
            header.createCell(1).setCellValue("ЗАКАЗ");
            header.createCell(2).setCellValue(priceHeader);
            header.createCell(3).setCellValue("Остаток");
            header.createCell(4).setCellValue("СУММА");

            int idx = 4;
            for (Object[] r : rows) {
                Row row = sheet.createRow(idx++);
                row.createCell(0).setCellValue((String) r[0]);
                if (r[1] != null) row.createCell(2).setCellValue((Double) r[1]);
                if (r[2] != null) row.createCell(3).setCellValue((Integer) r[2]);
            }
            wb.write(fos);
        }
    }
}
