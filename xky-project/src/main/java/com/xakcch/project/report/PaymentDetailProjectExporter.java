package com.xakcch.project.report;

import java.io.IOException;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import com.xakcch.common.annotation.Excel;
import com.xakcch.common.utils.DateUtils;
import com.xakcch.common.utils.file.FileUtils;
import com.xakcch.project.domain.vo.PaymentDetailExportVo;

/**
 * 到账明细导出器（一项目多行：合并列纵向合并，笔级列逐笔展开）
 *
 * <p>结构（与用户确认的样式一致）：
 * <ul>
 *   <li>工程编号 / 项目名称 / 客户全称 / 办结时间 / 金额合计(元) / 备注 → 合并单元格，跨该项目全部行；</li>
 *   <li>付款类型 / 金额(元) / 到账时间 / 付款单位 / 付款方式 → 每笔一行，按到账时间倒序逐笔展开；</li>
 *   <li>备注在合并单元格内以 \n 换行显示去重后的多笔备注。</li>
 * </ul>
 *
 * <p>表头、列宽、日期格式、BigDecimal 精度全部取自 {@link Excel} 注解；
 * 逐笔列 / 合并列的语义由 {@link #PER_PAYMENT_FIELDS} 白名单界定（其余字段一律合并）。</p>
 */
public class PaymentDetailProjectExporter
{
    /** 逐笔展开的字段（其余字段均按项目合并） */
    private static final Set<String> PER_PAYMENT_FIELDS = new HashSet<>(Arrays.asList(
            "paymentType", "amount", "payTime", "payUnit", "payMethod"));

    /** 每个文本行的行高（磅） */
    private static final float LINE_HEIGHT_PT = 15f;

    /** 单行最小行高（磅） */
    private static final float MIN_HEIGHT_PT = 20f;

    public static void export(HttpServletResponse response, List<PaymentDetailExportVo> list, String sheetName) throws IOException
    {
        List<Col> cols = resolveColumns();

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("utf-8");
        FileUtils.setAttachmentResponseHeader(response, sheetName + ".xlsx");

        XSSFWorkbook wb = new XSSFWorkbook();
        try
        {
            Sheet sheet = wb.createSheet(sheetName);
            CellStyle headStyle = headStyle(wb);
            CellStyle textStyle = textStyle(wb, false);
            CellStyle wrapStyle = textStyle(wb, true);
            CellStyle numberStyle = numberStyle(wb);
            CellStyle dateStyle = dateStyle(wb);

            // 表头
            Row head = sheet.createRow(0);
            head.setHeightInPoints(24f);
            for (int i = 0; i < cols.size(); i++)
            {
                Col c = cols.get(i);
                Cell cell = head.createCell(i);
                cell.setCellValue(c.excel.name());
                cell.setCellStyle(headStyle);
                sheet.setColumnWidth(i, (int) (c.excel.width() * 256));
            }

            int rowIdx = 1;
            for (PaymentDetailExportVo vo : list)
            {
                String[] payTypes = split(vo.getPaymentType());
                String[] amounts = split(vo.getAmount());
                String[] payTimes = split(vo.getPayTime());
                String[] payUnits = split(vo.getPayUnit());
                String[] payMethods = split(vo.getPayMethod());
                String[] remarks = split(vo.getRemark());

                int n = Math.max(1, vo.getLineCount());
                n = Math.max(n, Math.max(payTypes.length, Math.max(amounts.length,
                        Math.max(payTimes.length, Math.max(payUnits.length, payMethods.length)))));

                int firstRow = rowIdx;
                for (int k = 0; k < n; k++)
                {
                    Row row = sheet.createRow(rowIdx++);
                    // 合并单元格总高要能容纳备注的多行文本：每行至少容纳一行文本
                    float h = Math.max(MIN_HEIGHT_PT, (remarks.length <= n ? LINE_HEIGHT_PT : LINE_HEIGHT_PT * remarks.length / n) + 5f);
                    row.setHeightInPoints(h);

                    for (int i = 0; i < cols.size(); i++)
                    {
                        Col c = cols.get(i);
                        Cell cell = row.createCell(i);
                        String fn = c.field.getName();

                        if (PER_PAYMENT_FIELDS.contains(fn))
                        {
                            // 笔级列：每笔一行
                            String[] arr = arrayFor(fn, payTypes, amounts, payTimes, payUnits, payMethods);
                            cell.setCellValue(k < arr.length ? arr[k] : "");
                            cell.setCellStyle(textStyle);
                        }
                        else if (k == 0)
                        {
                            // 合并列：只写首行
                            Object v = value(vo, c.field);
                            if (v instanceof Number)
                            {
                                cell.setCellValue(((Number) v).doubleValue());
                                cell.setCellStyle(numberStyle);
                            }
                            else if (v instanceof Date)
                            {
                                cell.setCellValue(DateUtils.parseDateToStr(
                                        c.excel.dateFormat().isEmpty() ? "yyyy-MM-dd" : c.excel.dateFormat(),
                                        (Date) v));
                                cell.setCellStyle(dateStyle);
                            }
                            else
                            {
                                cell.setCellValue(v == null ? "" : String.valueOf(v));
                                cell.setCellStyle("remark".equals(fn) ? wrapStyle : textStyle);
                            }
                        }
                        else
                        {
                            cell.setCellStyle("remark".equals(fn) ? wrapStyle : textStyle);
                        }
                    }
                }

                int lastRow = rowIdx - 1;
                if (lastRow > firstRow)
                {
                    for (int i = 0; i < cols.size(); i++)
                    {
                        if (!PER_PAYMENT_FIELDS.contains(cols.get(i).field.getName()))
                        {
                            sheet.addMergedRegion(new CellRangeAddress(firstRow, lastRow, i, i));
                        }
                    }
                }
            }

            wb.write(response.getOutputStream());
            response.flushBuffer();
        }
        finally
        {
            wb.close();
        }
    }

    /** 按 sort 排序读取 VO 的 @Excel 字段，作为表头与列顺序的唯一出处 */
    private static List<Col> resolveColumns()
    {
        List<Col> cols = new ArrayList<>();
        for (Field field : PaymentDetailExportVo.class.getDeclaredFields())
        {
            Excel excel = field.getAnnotation(Excel.class);
            if (excel == null || !excel.isExport())
            {
                continue;
            }
            field.setAccessible(true);
            cols.add(new Col(field, excel));
        }
        cols.sort(Comparator.comparingInt(c -> c.excel.sort()));
        return cols;
    }

    private static String[] split(String s)
    {
        return (s == null || s.isEmpty()) ? new String[]{""} : s.split("\n", -1);
    }

    private static String[] arrayFor(String fn, String[] payTypes, String[] amounts,
            String[] payTimes, String[] payUnits, String[] payMethods)
    {
        if ("paymentType".equals(fn)) return payTypes;
        if ("amount".equals(fn)) return amounts;
        if ("payTime".equals(fn)) return payTimes;
        if ("payUnit".equals(fn)) return payUnits;
        if ("payMethod".equals(fn)) return payMethods;
        return new String[]{""};
    }

    private static Object value(PaymentDetailExportVo vo, Field field)
    {
        try
        {
            return field.get(vo);
        }
        catch (IllegalAccessException e)
        {
            return null;
        }
    }

    private static CellStyle headStyle(XSSFWorkbook wb)
    {
        CellStyle style = wb.createCellStyle();
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        style.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        Font font = wb.createFont();
        font.setBold(true);
        style.setFont(font);
        return style;
    }

    private static CellStyle textStyle(XSSFWorkbook wb, boolean wrap)
    {
        CellStyle style = wb.createCellStyle();
        style.setAlignment(HorizontalAlignment.LEFT);
        style.setVerticalAlignment(wrap ? VerticalAlignment.TOP : VerticalAlignment.CENTER);
        style.setWrapText(wrap);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        return style;
    }

    private static CellStyle numberStyle(XSSFWorkbook wb)
    {
        CellStyle style = wb.createCellStyle();
        style.setAlignment(HorizontalAlignment.RIGHT);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        DataFormat df = wb.createDataFormat();
        style.setDataFormat(df.getFormat("#,##0.00"));
        return style;
    }

    private static CellStyle dateStyle(XSSFWorkbook wb)
    {
        CellStyle style = wb.createCellStyle();
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        return style;
    }

    private static class Col
    {
        final Field field;
        final Excel excel;

        Col(Field field, Excel excel)
        {
            this.field = field;
            this.excel = excel;
        }
    }
}
