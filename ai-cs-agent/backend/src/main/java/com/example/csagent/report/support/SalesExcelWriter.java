package com.example.csagent.report.support;

import com.example.csagent.report.vo.DailySalesVO;
import com.example.csagent.report.vo.SalesDetailVO;
import com.example.csagent.report.vo.SalesReportVO;
import com.example.csagent.report.vo.SalesTotalsVO;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 把报表写成 xlsx。两个 Sheet：按天汇总 / 售货明细。
 *
 * <p>几个刻意的选择：
 * <ul>
 *   <li>金额写成数值 + 两位小数格式，不在 Java 里拼成字符串——财务拿到还能继续算；</li>
 *   <li>日期写 LocalDate 并配 yyyy-mm-dd 格式，不是文本，Excel 里能排序、能筛选；</li>
 *   <li>首行冻结 + 自动筛选，行数多了不迷路。</li>
 * </ul>
 */
public final class SalesExcelWriter {

    private static final String[] SUMMARY_HEAD = {
            "日期", "售货单数", "售货件数", "销售额", "退款金额", "净销售额", "客户数"
    };
    private static final String[] DETAIL_HEAD = {
            "日期", "订单号", "客户", "商品", "件数", "金额", "状态", "支付时间"
    };

    private SalesExcelWriter() {
    }

    public static byte[] write(SalesReportVO report, List<SalesDetailVO> details) {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            Styles styles = new Styles(workbook);
            writeSummary(workbook, styles, report);
            writeDetails(workbook, styles, details);

            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("导出 Excel 失败", e);
        }
    }

    private static void writeSummary(XSSFWorkbook workbook, Styles styles, SalesReportVO report) {
        Sheet sheet = workbook.createSheet("按天汇总");
        int[] widths = {14, 12, 12, 14, 14, 14, 10};
        applyWidths(sheet, widths);

        Row head = sheet.createRow(0);
        head.setHeightInPoints(24);
        for (int i = 0; i < SUMMARY_HEAD.length; i++) {
            write(head, i, SUMMARY_HEAD[i], styles.head);
        }

        int rowIndex = 1;
        for (DailySalesVO row : report.rows()) {
            Row r = sheet.createRow(rowIndex++);
            r.setHeightInPoints(20);
            write(r, 0, row.date(), styles.date);
            write(r, 1, row.orderCount(), styles.integer);
            write(r, 2, row.quantity(), styles.integer);
            write(r, 3, row.amount(), styles.money);
            write(r, 4, row.refundAmount(), styles.money);
            write(r, 5, row.netAmount(), styles.money);
            write(r, 6, row.customerCount(), styles.integer);
        }

        // 合计行：日期列写「合计」，数字列求和，加粗底色
        SalesTotalsVO totals = report.totals();
        Row total = sheet.createRow(rowIndex);
        total.setHeightInPoints(22);
        write(total, 0, "合计（" + report.startDate() + " ~ " + report.endDate() + "）", styles.total);
        write(total, 1, totals.orderCount(), styles.totalInteger);
        write(total, 2, totals.quantity(), styles.totalInteger);
        write(total, 3, totals.amount(), styles.totalMoney);
        write(total, 4, totals.refundAmount(), styles.totalMoney);
        write(total, 5, totals.netAmount(), styles.totalMoney);
        write(total, 6, totals.customerCount(), styles.totalInteger);

        sheet.createFreezePane(0, 1);
        sheet.setAutoFilter(new CellRangeAddress(0, Math.max(rowIndex - 1, 1), 0, SUMMARY_HEAD.length - 1));
    }

    private static void writeDetails(XSSFWorkbook workbook, Styles styles, List<SalesDetailVO> details) {
        Sheet sheet = workbook.createSheet("售货明细");
        int[] widths = {14, 22, 14, 34, 10, 14, 12, 20};
        applyWidths(sheet, widths);

        Row head = sheet.createRow(0);
        head.setHeightInPoints(24);
        for (int i = 0; i < DETAIL_HEAD.length; i++) {
            write(head, i, DETAIL_HEAD[i], styles.head);
        }

        int rowIndex = 1;
        for (SalesDetailVO d : details) {
            LocalDateTime time = d.payTime() != null ? d.payTime() : d.createdAt();
            Row r = sheet.createRow(rowIndex++);
            r.setHeightInPoints(20);
            write(r, 0, time == null ? null : time.toLocalDate(), styles.date);
            write(r, 1, d.orderNo(), styles.text);
            write(r, 2, d.customerName() == null ? "—" : d.customerName(), styles.text);
            write(r, 3, d.productName(), styles.text);
            write(r, 4, d.quantity(), styles.integer);
            write(r, 5, d.amount(), styles.money);
            write(r, 6, d.statusText(), styles.text);
            write(r, 7, d.payTime(), styles.dateTime);
        }

        sheet.createFreezePane(0, 1);
        sheet.setAutoFilter(new CellRangeAddress(0, Math.max(details.size(), 1), 0, DETAIL_HEAD.length - 1));
    }

    private static void applyWidths(Sheet sheet, int[] widths) {
        for (int i = 0; i < widths.length; i++) {
            sheet.setColumnWidth(i, widths[i] * 256);
        }
    }

    private static void write(Row row, int index, Object value, CellStyle style) {
        Cell cell = row.createCell(index);
        cell.setCellStyle(style);
        if (value == null) {
            cell.setBlank();
        } else if (value instanceof BigDecimal number) {
            cell.setCellValue(number.doubleValue());
        } else if (value instanceof Long || value instanceof Integer) {
            cell.setCellValue(((Number) value).doubleValue());
        } else if (value instanceof LocalDate date) {
            cell.setCellValue(date);
        } else if (value instanceof LocalDateTime dateTime) {
            cell.setCellValue(dateTime);
        } else {
            cell.setCellValue(String.valueOf(value));
        }
    }

    /** 样式集中在这里建一次，避免每写一格 new 一个（POI 的样式数量有上限） */
    private static final class Styles {

        private final CellStyle head;
        private final CellStyle text;
        private final CellStyle date;
        private final CellStyle dateTime;
        private final CellStyle integer;
        private final CellStyle money;
        private final CellStyle total;
        private final CellStyle totalInteger;
        private final CellStyle totalMoney;

        private Styles(XSSFWorkbook workbook) {
            Font headFont = workbook.createFont();
            headFont.setBold(true);
            headFont.setColor(IndexedColors.WHITE.getIndex());
            headFont.setFontHeightInPoints((short) 11);

            this.head = workbook.createCellStyle();
            this.head.setFont(headFont);
            fill(this.head, 0x0E3A5F);
            this.head.setAlignment(HorizontalAlignment.CENTER);
            this.head.setVerticalAlignment(VerticalAlignment.CENTER);
            border(this.head);

            this.text = body(workbook, null);
            this.date = body(workbook, "yyyy-mm-dd");
            this.dateTime = body(workbook, "yyyy-mm-dd hh:mm:ss");
            this.integer = body(workbook, "0");
            this.money = body(workbook, "#,##0.00");

            Font totalFont = workbook.createFont();
            totalFont.setBold(true);

            this.total = workbook.createCellStyle();
            this.total.setFont(totalFont);
            fill(this.total, 0xE6ECF5);
            this.total.setVerticalAlignment(VerticalAlignment.CENTER);
            border(this.total);

            this.totalInteger = copyWithFormat(workbook, this.total, "0");
            this.totalMoney = copyWithFormat(workbook, this.total, "#,##0.00");
        }

        private CellStyle body(XSSFWorkbook workbook, String dataFormat) {
            return copyWithFormat(workbook, base(workbook), dataFormat);
        }

        private CellStyle base(XSSFWorkbook workbook) {
            CellStyle style = workbook.createCellStyle();
            style.setVerticalAlignment(VerticalAlignment.CENTER);
            border(style);
            return style;
        }

        /** cloneStyleFrom 之后必须换掉数字格式，所以每次都从一份干净样式拷 */
        private CellStyle copyWithFormat(XSSFWorkbook workbook, CellStyle source, String dataFormat) {
            CellStyle style = workbook.createCellStyle();
            style.cloneStyleFrom(source);
            if (dataFormat != null) {
                style.setDataFormat(workbook.createDataFormat().getFormat(dataFormat));
            }
            return style;
        }

        /** CellStyle 上没有 XSSFColor 重载，底色只能强转成 XSSFCellStyle 设置 */
        private void fill(CellStyle style, int rgb) {
            XSSFCellStyle xssf = (XSSFCellStyle) style;
            xssf.setFillForegroundColor(new XSSFColor(new byte[]{
                    (byte) ((rgb >> 16) & 0xFF), (byte) ((rgb >> 8) & 0xFF), (byte) (rgb & 0xFF)}, null));
            xssf.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        }

        private void border(CellStyle style) {
            style.setBorderTop(BorderStyle.THIN);
            style.setBorderBottom(BorderStyle.THIN);
            style.setBorderLeft(BorderStyle.THIN);
            style.setBorderRight(BorderStyle.THIN);
            style.setTopBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
            style.setBottomBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
            style.setLeftBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
            style.setRightBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
        }
    }
}
