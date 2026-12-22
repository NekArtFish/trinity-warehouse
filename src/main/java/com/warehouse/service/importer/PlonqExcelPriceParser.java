package com.warehouse.service.importer;

import org.apache.poi.ss.usermodel.*;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

@Component
public class PlonqExcelPriceParser implements PriceListParser {

    @Override
    public ParsedPriceList parse(InputStream inputStream, String originalFilename) {
        try (Workbook workbook = WorkbookFactory.create(inputStream)) {
            Sheet sheet = workbook.getSheetAt(0);
            DataFormatter formatter = new DataFormatter();

            int headerRowIdx = findHeaderRow(sheet, formatter);
            Row headerRow = sheet.getRow(headerRowIdx);

            int nameCol = -1;
            int priceCol = -1;
            int stockCol = -1;
            String priceType = "S";

            for (Cell cell : headerRow) {
                String text = cleanText(formatter.formatCellValue(cell));
                String upper = text.toUpperCase(Locale.ROOT);
                if (upper.equals("НАИМЕНОВАНИЕ")) {
                    nameCol = cell.getColumnIndex();
                } else if (upper.equals("S") || upper.equals("SR") || upper.equals("XL")) {
                    priceCol = cell.getColumnIndex();
                    priceType = upper;
                } else if (upper.equals("ОСТАТОК")) {
                    stockCol = cell.getColumnIndex();
                }
            }

            if (nameCol == -1 || priceCol == -1 || stockCol == -1) {
                throw new IllegalArgumentException("Не найдены обязательные колонки (Наименование / Цена / Остаток)");
            }

            List<ParsedPriceList.ParsedCategory> categories = new ArrayList<>();
            String currentCategoryName = "Без категории";
            List<ParsedPriceList.ParsedProduct> currentProducts = new ArrayList<>();
            int categoryOrder = 0;
            boolean hasReMarker = false;

            for (int r = headerRowIdx + 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;

                String rawName = cleanName(formatter.formatCellValue(row.getCell(nameCol)));
                if (rawName.isBlank()) continue;

                BigDecimal price = readDecimal(row.getCell(priceCol));
                Integer stock = readInteger(row.getCell(stockCol));

                if (price != null && price.compareTo(BigDecimal.ZERO) > 0) {
                    if (rawName.endsWith(" РЕ") || rawName.contains(" РЕ ")) {
                        hasReMarker = true;
                    }
                    int safeStock = (stock != null && stock > 0) ? stock : 0;
                    currentProducts.add(new ParsedPriceList.ParsedProduct(
                            rawName,
                            normalizeForSearch(rawName),
                            price,
                            safeStock
                    ));
                } else {
                    if (!currentProducts.isEmpty()) {
                        categories.add(new ParsedPriceList.ParsedCategory(
                                currentCategoryName,
                                categoryOrder++,
                                List.copyOf(currentProducts)
                        ));
                        currentProducts.clear();
                    }
                    currentCategoryName = rawName;
                }
            }

            if (!currentProducts.isEmpty()) {
                categories.add(new ParsedPriceList.ParsedCategory(
                        currentCategoryName,
                        categoryOrder,
                        List.copyOf(currentProducts)
                ));
            }

            String lineCode = detectLineCode(originalFilename, hasReMarker);
            return new ParsedPriceList(lineCode, priceType, categories);

        } catch (Exception e) {
            throw new RuntimeException("Ошибка парсинга Excel-прайса: " + e.getMessage(), e);
        }
    }

    private int findHeaderRow(Sheet sheet, DataFormatter formatter) {
        for (int r = 0; r <= Math.min(15, sheet.getLastRowNum()); r++) {
            Row row = sheet.getRow(r);
            if (row == null) continue;
            for (Cell cell : row) {
                if ("НАИМЕНОВАНИЕ".equalsIgnoreCase(cleanText(formatter.formatCellValue(cell)))) {
                    return r;
                }
            }
        }
        throw new IllegalArgumentException("В первых 15 строках не найдена шапка 'Наименование'");
    }

    private String detectLineCode(String filename, boolean hasReMarker) {
        if (filename != null) {
            String lower = filename.toLowerCase(Locale.ROOT);
            if (lower.contains("2 линия") || lower.contains("2линия")) return "LINE_2";
            if (lower.contains("1 линия") || lower.contains("1линия")) return "LINE_1";
        }
        return hasReMarker ? "LINE_2" : "LINE_1";
    }

    private BigDecimal readDecimal(Cell cell) {
        if (cell == null) return null;
        try {
            if (cell.getCellType() == CellType.NUMERIC) {
                return BigDecimal.valueOf(cell.getNumericCellValue()).setScale(2, RoundingMode.HALF_UP);
            }
            if (cell.getCellType() == CellType.STRING) {
                String val = cleanText(cell.getStringCellValue()).replace(",", ".");
                return val.isBlank() ? null : new BigDecimal(val).setScale(2, RoundingMode.HALF_UP);
            }
        } catch (NumberFormatException ignored) {}
        return null;
    }

    private Integer readInteger(Cell cell) {
        BigDecimal dec = readDecimal(cell);
        return dec == null ? null : dec.intValue();
    }

    private String cleanName(String text) {
        if (text == null) return "";
        return text.replace('\u00A0', ' ').replaceAll("\\s+", " ").trim();
    }

    private String cleanText(String text) {
        return cleanName(text);
    }

    public static String normalizeForSearch(String text) {
        return text.replace('\u00A0', ' ')
                .replaceAll("\\s+", " ")
                .trim()
                .toLowerCase(Locale.ROOT);
    }
}
