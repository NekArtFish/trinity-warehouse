package com.warehouse.service.order;

import com.warehouse.domain.entity.Order;
import com.warehouse.domain.entity.OrderItem;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
public class OrderExcelExporter {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

    @Transactional(readOnly = true)
    public byte[] exportOrderToExcel(Order order, List<OrderItem> items) {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Заказ №" + order.getId());
            sheet.getPrintSetup().setFitWidth((short) 1);
            sheet.setFitToPage(true);

            DataFormat dataFormat = wb.createDataFormat();

            Font boldFont = wb.createFont();
            boldFont.setBold(true);
            boldFont.setFontHeightInPoints((short) 11);

            Font titleFont = wb.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short) 14);

            CellStyle titleStyle = wb.createCellStyle();
            titleStyle.setFont(titleFont);

            CellStyle infoLabelStyle = wb.createCellStyle();
            infoLabelStyle.setFont(boldFont);
            infoLabelStyle.setAlignment(HorizontalAlignment.LEFT);

            CellStyle infoValueStyle = wb.createCellStyle();
            infoValueStyle.setAlignment(HorizontalAlignment.LEFT);
            infoValueStyle.setWrapText(true);

            CellStyle highlightValueStyle = wb.createCellStyle();
            highlightValueStyle.setFont(boldFont);
            highlightValueStyle.setFillForegroundColor(IndexedColors.LIGHT_YELLOW.getIndex());
            highlightValueStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            highlightValueStyle.setAlignment(HorizontalAlignment.LEFT);

            CellStyle tableHeaderStyle = wb.createCellStyle();
            tableHeaderStyle.setFont(boldFont);
            tableHeaderStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            tableHeaderStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            tableHeaderStyle.setAlignment(HorizontalAlignment.CENTER);
            tableHeaderStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            applyThinBorders(tableHeaderStyle);

            CellStyle centerCellStyle = wb.createCellStyle();
            centerCellStyle.setAlignment(HorizontalAlignment.CENTER);
            centerCellStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            applyThinBorders(centerCellStyle);

            CellStyle nameCellStyle = wb.createCellStyle();
            nameCellStyle.setAlignment(HorizontalAlignment.LEFT);
            nameCellStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            nameCellStyle.setWrapText(true);
            applyThinBorders(nameCellStyle);

            CellStyle moneyCellStyle = wb.createCellStyle();
            moneyCellStyle.setAlignment(HorizontalAlignment.RIGHT);
            moneyCellStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            moneyCellStyle.setDataFormat(dataFormat.getFormat("#,##0.00"));
            applyThinBorders(moneyCellStyle);

            CellStyle totalLabelStyle = wb.createCellStyle();
            totalLabelStyle.setFont(boldFont);
            totalLabelStyle.setAlignment(HorizontalAlignment.RIGHT);
            totalLabelStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            totalLabelStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            applyThinBorders(totalLabelStyle);

            CellStyle totalQtyStyle = wb.createCellStyle();
            totalQtyStyle.setFont(boldFont);
            totalQtyStyle.setAlignment(HorizontalAlignment.CENTER);
            totalQtyStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            totalQtyStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            applyThinBorders(totalQtyStyle);

            CellStyle totalMoneyStyle = wb.createCellStyle();
            totalMoneyStyle.setFont(boldFont);
            totalMoneyStyle.setAlignment(HorizontalAlignment.RIGHT);
            totalMoneyStyle.setDataFormat(dataFormat.getFormat("#,##0.00"));
            totalMoneyStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            totalMoneyStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            applyThinBorders(totalMoneyStyle);
            int r = 0;
            Row titleRow = sheet.createRow(r);
            titleRow.setHeightInPoints(24);
            Cell titleCell = titleRow.createCell(0);
            titleCell.setCellValue("ЗАКАЗ НА ОТГРУЗКУ № " + order.getId() + " от " + order.getCreatedAt().format(DATE_FMT));
            titleCell.setCellStyle(titleStyle);
            sheet.addMergedRegion(new CellRangeAddress(r, r, 0, 4));
            r += 2;

            r = addMergedInfoRow(sheet, r, "Линия отгрузки:", order.getLine().getName().toUpperCase(), infoLabelStyle, highlightValueStyle);
            String payLabel = "CASHLESS".equalsIgnoreCase(order.getPaymentType()) ? "БЕЗНАЛ (/ 0.9)" : "НАЛИЧНЫЕ";
            r = addMergedInfoRow(sheet, r, "Форма оплаты:",
                    payLabel + "  |  Колонка: " + order.getPriceType() + "  |  Скидка: " + order.getDiscountPercent() + "%",
                    infoLabelStyle, highlightValueStyle);
            r = addMergedInfoRow(sheet, r, "Клиент (Юр. лицо):", order.getClient().getLegalName(), infoLabelStyle, infoValueStyle);
            r = addMergedInfoRow(sheet, r, "Адрес доставки:", order.getClient().getAddress(), infoLabelStyle, infoValueStyle);
            r = addMergedInfoRow(sheet, r, "Торговый:", order.getManager().getFullName(), infoLabelStyle, infoValueStyle);
            if (order.getComment() != null && !order.getComment().isBlank()) {
                r = addMergedInfoRow(sheet, r, "Комментарий:", order.getComment(), infoLabelStyle, infoValueStyle);
            }

            r++;

            Row header = sheet.createRow(r++);
            header.setHeightInPoints(24);
            String[] headers = {"№", "Наименование (для 1С)", "Кол-во", "Цена, руб.", "Сумма, руб."};
            for (int i = 0; i < headers.length; i++) {
                Cell cell = header.createCell(i);
                cell.setCellValue(headers[i]);
                cell.setCellStyle(tableHeaderStyle);
            }

            int firstDataRowExcel = r + 1;
            int index = 1;
            for (OrderItem item : items) {
                Row row = sheet.createRow(r);
                row.setHeightInPoints(22);
                int excelRowNum = r + 1;

                Cell c0 = row.createCell(0);
                c0.setCellValue(index++);
                c0.setCellStyle(centerCellStyle);

                Cell c1 = row.createCell(1);
                c1.setCellValue(item.getProduct().getRawName());
                c1.setCellStyle(nameCellStyle);

                Cell c2 = row.createCell(2);
                c2.setCellValue(item.getQuantity());
                c2.setCellStyle(centerCellStyle);

                Cell c3 = row.createCell(3);
                c3.setCellValue(item.getPriceAtOrder().doubleValue());
                c3.setCellStyle(moneyCellStyle);

                Cell c4 = row.createCell(4);
                c4.setCellFormula("C" + excelRowNum + "*D" + excelRowNum);
                c4.setCellStyle(moneyCellStyle);

                r++;
            }
            int lastDataRowExcel = r;

            Row totalRow = sheet.createRow(r);
            totalRow.setHeightInPoints(24);

            Cell t0 = totalRow.createCell(0);
            t0.setCellStyle(totalLabelStyle);
            Cell t1 = totalRow.createCell(1);
            t1.setCellValue("ИТОГО ПО ЗАКАЗУ:");
            t1.setCellStyle(totalLabelStyle);
            sheet.addMergedRegion(new CellRangeAddress(r, r, 0, 1));

            Cell totalQtyCell = totalRow.createCell(2);
            totalQtyCell.setCellFormula("SUM(C" + firstDataRowExcel + ":C" + lastDataRowExcel + ")");
            totalQtyCell.setCellStyle(totalQtyStyle);

            Cell t3 = totalRow.createCell(3);
            t3.setCellStyle(totalLabelStyle);

            Cell totalAmountCell = totalRow.createCell(4);
            totalAmountCell.setCellFormula("SUM(E" + firstDataRowExcel + ":E" + lastDataRowExcel + ")");
            totalAmountCell.setCellStyle(totalMoneyStyle);

            sheet.setColumnWidth(0, 1800);
            sheet.setColumnWidth(1, 16500);
            sheet.setColumnWidth(2, 3200);
            sheet.setColumnWidth(3, 4200);
            sheet.setColumnWidth(4, 4800);

            wb.write(out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new RuntimeException("Ошибка генерации Excel-заказа: " + e.getMessage(), e);
        }
    }

    private int addMergedInfoRow(Sheet sheet, int rowIdx, String label, String value,
                                 CellStyle labelStyle, CellStyle valueStyle) {
        Row row = sheet.createRow(rowIdx);
        row.setHeightInPoints(20);

        Cell c0 = row.createCell(0);
        c0.setCellValue(label);
        c0.setCellStyle(labelStyle);
        sheet.addMergedRegion(new CellRangeAddress(rowIdx, rowIdx, 0, 1));

        Cell c2 = row.createCell(2);
        c2.setCellValue(value);
        c2.setCellStyle(valueStyle);
        sheet.addMergedRegion(new CellRangeAddress(rowIdx, rowIdx, 2, 4));

        return rowIdx + 1;
    }

    private void applyThinBorders(CellStyle style) {
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
    }
}
