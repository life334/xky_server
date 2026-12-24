package com.xakcch.project.domain.vo;

import java.math.BigDecimal;
import java.util.Date;
import com.xakcch.common.annotation.Excel;

/**
 * 到账明细导出行（「到账统计」页签导出）
 *
 * <p>一个项目一行：项目级列取单值；付款类型 / 金额 / 到账时间 / 付款单位 / 付款方式 / 备注
 * 为笔级列，单元格内以换行分隔多笔（第 N 行对应第 N 笔，按到账时间倒序），各列严格对齐；
 * 另附「金额合计」列（命中笔求和，退款负值冲减）。</p>
 *
 * @author liuyonghui
 */
public class PaymentDetailExportVo
{
    @Excel(name = "工程编号", sort = 1, width = 20)
    private String projectCode;

    /** 「项目名称」已按需求改为「项目类别」（取 proj_category.name） */
    @Excel(name = "项目类别", sort = 2, width = 34)
    private String categoryName;

    @Excel(name = "客户全称", sort = 3, width = 34)
    private String clientUnit;

    @Excel(name = "办结时间", sort = 4, width = 13, dateFormat = "yyyy-MM-dd")
    private Date closeTime;

    /** 笔级多行：每笔一行，按到账时间倒序 */
    @Excel(name = "付款类型", sort = 5, width = 12, wrapText = true)
    private String paymentType;

    /** 笔级多行：每笔金额一行（退款为负） */
    @Excel(name = "金额(元)", sort = 6, width = 16)
    private String amount;

    /** 笔级多行：每笔到账时间一行 */
    @Excel(name = "到账时间", sort = 8, width = 13)
    private String payTime;

    /** 笔级多行：每笔付款单位一行 */
    @Excel(name = "付款单位", sort = 9, width = 30)
    private String payUnit;

    /** 笔级多行：每笔付款方式一行 */
    @Excel(name = "付款方式", sort = 10, width = 14)
    private String payMethod;

    /** 笔级多行：每笔备注一行 */
    @Excel(name = "备注", sort = 11, width = 30, wrapText = true)
    private String remark;

    @Excel(name = "金额合计(元)", sort = 7, width = 18, scale = 2)
    private BigDecimal totalAmount;

    /** 该项目命中的到账笔数（不导出，供导出器按笔数设置行高） */
    private int lineCount;

    public PaymentDetailExportVo()
    {
    }

    public PaymentDetailExportVo(String projectCode, String categoryName, String clientUnit,
            Date closeTime, String paymentType, String amount, String payTime,
            String payUnit, String payMethod, String remark, BigDecimal totalAmount, int lineCount)
    {
        this.projectCode = projectCode;
        this.categoryName = categoryName;
        this.clientUnit = clientUnit;
        this.closeTime = closeTime;
        this.paymentType = paymentType;
        this.amount = amount;
        this.payTime = payTime;
        this.payUnit = payUnit;
        this.payMethod = payMethod;
        this.remark = remark;
        this.totalAmount = totalAmount;
        this.lineCount = lineCount;
    }

    public String getProjectCode()
    {
        return projectCode;
    }

    public void setProjectCode(String projectCode)
    {
        this.projectCode = projectCode;
    }

    public String getCategoryName()
    {
        return categoryName;
    }

    public void setCategoryName(String categoryName)
    {
        this.categoryName = categoryName;
    }

    public String getClientUnit()
    {
        return clientUnit;
    }

    public void setClientUnit(String clientUnit)
    {
        this.clientUnit = clientUnit;
    }

    public Date getCloseTime()
    {
        return closeTime;
    }

    public void setCloseTime(Date closeTime)
    {
        this.closeTime = closeTime;
    }

    public String getPaymentType()
    {
        return paymentType;
    }

    public void setPaymentType(String paymentType)
    {
        this.paymentType = paymentType;
    }

    public String getAmount()
    {
        return amount;
    }

    public void setAmount(String amount)
    {
        this.amount = amount;
    }

    public String getPayTime()
    {
        return payTime;
    }

    public void setPayTime(String payTime)
    {
        this.payTime = payTime;
    }

    public String getPayUnit()
    {
        return payUnit;
    }

    public void setPayUnit(String payUnit)
    {
        this.payUnit = payUnit;
    }

    public String getPayMethod()
    {
        return payMethod;
    }

    public void setPayMethod(String payMethod)
    {
        this.payMethod = payMethod;
    }

    public String getRemark()
    {
        return remark;
    }

    public void setRemark(String remark)
    {
        this.remark = remark;
    }

    public BigDecimal getTotalAmount()
    {
        return totalAmount;
    }

    public void setTotalAmount(BigDecimal totalAmount)
    {
        this.totalAmount = totalAmount;
    }

    public int getLineCount()
    {
        return lineCount;
    }

    public void setLineCount(int lineCount)
    {
        this.lineCount = lineCount;
    }
}
