package com.xakcch.project.domain;

import java.math.BigDecimal;
import java.util.Date;
import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.commons.lang3.builder.ToStringStyle;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.xakcch.common.annotation.Excel;
import com.xakcch.common.core.domain.BaseEntity;

/**
 * 项目主表 proj_project
 *
 * @author liuyonghui
 */
public class ProjProject extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 项目ID */
    private Long id;

    /** 工程编号 */
    @Excel(name = "工程编号")
    private String projectCode;

    /** 项目名称 */
    @Excel(name = "项目名称")
    private String projectName;

    /** 工程项目：存放项目所属类别名称（历史列名 engineering_project，与 project_category_id 同源）
     *  @Excel 名保持“工程项目”不动——它同时是项目导入模板表头与导入解析的匹配键，改了会打断导入。 */
    @Excel(name = "工程项目")
    private String engineeringProject;

    /** 项目类别ID（小类），关联 proj_category.id */
    private Long projectCategoryId;

    /** 委托单位 */
    @Excel(name = "委托单位")
    private String clientUnit;

    /**
     * 委托单位性质（字典 proj_client_unit_nature）
     * government=政府机关 / institution=事业单位 / state_owned=国有企业 / private=民营企业 /
     * collective=集体企业 / foreign=外资（含合资） / other=其他
     * 注意：与 projectNature（项目性质：常规 / 指令性任务）无关，二者独立。
     * 刻意不加 @Excel——导入不读取该列，避免污染导入模板表头。
     */
    private String clientUnitNature;

    /** 联系人 */
    @Excel(name = "联系人")
    private String contactName;

    /** 联系电话 */
    @Excel(name = "联系电话")
    private String contactPhone;

    /** 工程地点 */
    @Excel(name = "工程地点")
    private String projectLocation;

    /** 合同ID，关联 proj_contract.id */
    private Long contractId;

    /** 项目来源（import=历史数据导入 manual=手动新增/粘贴） */
    private String dataSource;

    /** 项目状态 */
    private String status;

    /**
     * 项目性质：normal=市场性任务（外部产值计入应收）；mandate=指令性任务
     * （外部产值不计入应收 / 全量外部产值，仅内部产值计入）
     */
    @Excel(name = "项目性质")
    private String projectNature;

    /** 动态字段数据（JSONB） */
    private String extraData;

    /** 删除标志（0正常 2删除） */
    private String delFlag;

    /** 关联定线项目ID（验线项目关联对应的定线项目） */
    private Long relatedProjectId;

    /** 关联定线编号（手输文本：系统中不存在该定线项目时使用；有关联项目时以 relatedProjectId 为准） */
    private String relatedProjectCodeText;

    /** 安排日期 */
    @Excel(name = "安排日期", dateFormat = "yyyy-MM-dd")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private java.util.Date assignDate;

    /** 工期要求（天） */
    @Excel(name = "工期要求")
    private Integer durationRequire;

    /** 总时长（天） */
    @Excel(name = "总时长")
    private Integer totalDuration;

    /** 办结时间（状态流转为 closed 时写入，报表/补验线用） */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private java.util.Date closeTime;

    /** 拟上报时间（项目级，用户在费用结算「到账信息」编辑弹窗里选择；到账统计/报表按此归集） */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @Excel(name = "拟上报时间", width = 30, dateFormat = "yyyy-MM-dd")
    private java.util.Date planReportTime;

    /**
     * 到账备注（项目级，sql/39）。
     * 来源：费用结算「到账信息」弹窗里唯一的「备注」输入框。
     * 为什么提到项目级：备注原来只存在 proj_payment.remark（挂在付款行上），项目没有任何付款行时
     * （用户只填备注、金额/时间都不填）保存会被「空行防御」整行跳过，备注直接丢失。
     * 读取口径：项目级有值优先；为空回退到付款行备注聚合（ProjSettlementController#payRemarks）。
     */
    private String payRemark;

    // ===== 以下为非持久化字段，列表/详情展示用 =====

    /** 项目类别名称（JOIN proj_category，仅列表展示用，不再参与Excel导入导出） */
    private String categoryName;

    /** 合同名称（JOIN proj_contract） */
    private String contractName;

    /** 合同编号（JOIN proj_contract） */
    private String contractNo;

    /** 关联定线项目工程编号（JOIN proj_project，仅展示用） */
    private String relatedProjectCode;

    /** 负责人姓名列表（逗号分隔，JOIN proj_leader + sys_user） */
    @Excel(name = "项目负责人")
    private String leaderNames;

    /** 合同金额（JOIN proj_contract，仅列表展示/下钻弹窗用） */
    private BigDecimal contractAmount;

    /** 内部产值合计（proj_workload 汇总，仅列表展示/下钻弹窗用） */
    private BigDecimal internalOutput;

    /** 外部产值合计（proj_workload 汇总，仅列表展示/下钻弹窗用） */
    private BigDecimal externalOutput;

    /**
     * 在办超期工作日数（仅列表展示用，运行期回填，不入库）。
     * >0 表示在办且已越过应完成线，值为已超期的工作日数；null/0 表示未超期。
     * 口径唯一出处：ProjDashboardServiceImpl 的工作日算法（仅手动录入 data_source='manual'）。
     */
    private Integer overdueDays;

    /** 负责人用户ID数组（表单提交用） */
    private Long[] leaderIds;

    /** 【导入】备注 → BaseEntity.remark */
    @Excel(name = "备注")
    private String importRemark;

    // ===== 以下为 Excel 导入专用字段（transient，不存入 proj_project） =====

    /** 【导入】分配日期 → proj_task.assign_date */
    @Excel(name = "分配日期", dateFormat = "yyyy-MM-dd")
    private java.util.Date importTaskAssignDate;

    /** 【导入】验收日期 → proj_task.actual_finish_date */
    @Excel(name = "验收日期", dateFormat = "yyyy-MM-dd")
    private java.util.Date importTaskFinishDate;

    /** 【导入】总时长 → proj_task.total_duration */
    @Excel(name = "总时长")
    private Integer importTaskDuration;

    // ===== 以下为列表查询专用字段 =====

    /** 全局关键字搜索（匹配工程编号/项目名称/委托单位/项目类别/联系人/工程地点） */
    private String keyword;

    // ===== 以下为首笔付款字段（表单提交用，非持久化） =====

    /** 首笔付款金额 */
    private transient BigDecimal firstPaymentAmount;

    /** 首笔付款时间 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private transient Date firstPaymentTime;

    /** 首笔付款单位 */
    private transient String firstPaymentUnit;

    /** 首笔付款方式 */
    private transient String firstPaymentMethod;

    /** 负责人筛选（proj_leader.user_id） */
    private Long leaderId;

    /** 安排日期范围起始 */
    private String assignDateBegin;

    /** 安排日期范围结束 */
    private String assignDateEnd;

    /** 录入状态筛选-工作量：done=已录入（有工作量记录）/ undone=未录入 / null 或 all=不限 */
    private String workloadEntry;

    /** 录入状态筛选-到账：done=已录入（有预付款或尾款）/ undone=未录入 / null 或 all=不限 */
    private String paymentEntry;

    /** 录入状态筛选-发票：true=只看「已开未付」/ 其他=不限 */
    private String invoiceUnpaid;

    /** 快捷筛选：true=只看「已定未验」（项目类别为管线定线，且未被验线项目关联） */
    private String lineSetUnverified;

    /** 快捷筛选：true=只看「已定已验」（项目类别为管线定线，且已被其他项目通过关联定线引用） */
    private String lineSetVerified;

    /** 高级筛选（查询用）：输入定线编号，反查关联该定线编号的项目 */
    private String relatedLineSetCode;

    /** 合同状态筛选（首页驾驶舱下钻）：bound=已关联合同 / unbound=未关联合同 */
    private String contractStatus;

    /** 超期筛选（首页驾驶舱下钻）：true=仅看在办超期项目（工作日口径，仅手动录入项目） */
    private String overdue;

    /** 办结日期范围起始（查询用，非持久化） */
    private String closeDateBegin;

    /** 办结日期范围结束（查询用，非持久化） */
    private String closeDateEnd;

    /** 拟上报时间范围起始（查询用，非持久化） */
    private String planReportTimeBegin;

    /** 拟上报时间范围结束（查询用，非持久化） */
    private String planReportTimeEnd;

    /**
     * 到账时间范围起始（查询用，非持久化）：付款笔级 proj_payment.pay_time，
     * 只认预付款 / 尾款（payment_type in ('advance','final')），退款不算到账。
     */
    private String payTimeBegin;

    /** 到账时间范围结束（查询用，非持久化） */
    private String payTimeEnd;

    /** 录入日期（新增口）范围起始（查询用，非持久化）——全量按「项目创建日期」create_time */
    private String newDateBegin;

    /** 录入日期（新增口）范围结束（查询用，非持久化） */
    private String newDateEnd;

    /** 项目类别ID集合（查询用，非持久化；类别画像/饼图桶下钻使用，含小类多选） */
    private Long[] projectCategoryIds;

    /**
     * 「其它」桶下钻标记（查询用，非持久化）：为 true 时，类别过滤连同「未分类」
     * （project_category_id 为空）的项目一并纳入。
     * 背景：看板按「类别名 → 桶」映射，映射不上的类别与「无类别」项目恒落「其它」桶；
     * 若下钻只按小类 id 的 IN 列表过滤，无类别项目（NULL 不匹配任何 IN）会被排除
     * ⇒ 桶内数字有值、点开明细为空。故「其它」桶下钻须带上本标记。
     */
    private String categoryIncludeNull;

    /** 排序字段（查询用，非持久化）：合同额/产值排序，如 contractAmount_desc / internalOutput_desc / externalOutput_desc */
    private String outputOrder;

    public Long getId()
    {
        return id;
    }

    public void setId(Long id)
    {
        this.id = id;
    }

    public String getProjectCode()
    {
        return projectCode;
    }

    public void setProjectCode(String projectCode)
    {
        this.projectCode = projectCode;
    }

    public String getProjectName()
    {
        return projectName;
    }

    public void setProjectName(String projectName)
    {
        this.projectName = projectName;
    }

    public String getEngineeringProject()
    {
        return engineeringProject;
    }

    public void setEngineeringProject(String engineeringProject)
    {
        this.engineeringProject = engineeringProject;
    }

    public Long getProjectCategoryId()
    {
        return projectCategoryId;
    }

    public void setProjectCategoryId(Long projectCategoryId)
    {
        this.projectCategoryId = projectCategoryId;
    }

    public String getClientUnit()
    {
        return clientUnit;
    }

    public void setClientUnit(String clientUnit)
    {
        this.clientUnit = clientUnit;
    }

    public String getClientUnitNature()
    {
        return clientUnitNature;
    }

    public void setClientUnitNature(String clientUnitNature)
    {
        this.clientUnitNature = clientUnitNature;
    }

    public String getContactName()
    {
        return contactName;
    }

    public void setContactName(String contactName)
    {
        this.contactName = contactName;
    }

    public String getContactPhone()
    {
        return contactPhone;
    }

    public void setContactPhone(String contactPhone)
    {
        this.contactPhone = contactPhone;
    }

    public String getProjectLocation()
    {
        return projectLocation;
    }

    public void setProjectLocation(String projectLocation)
    {
        this.projectLocation = projectLocation;
    }

    public Long getContractId()
    {
        return contractId;
    }

    public void setContractId(Long contractId)
    {
        this.contractId = contractId;
    }

    public String getDataSource()
    {
        return dataSource;
    }

    public void setDataSource(String dataSource)
    {
        this.dataSource = dataSource;
    }

    public String getStatus()
    {
        return status;
    }

    public void setStatus(String status)
    {
        this.status = status;
    }

    public String getProjectNature()
    {
        return projectNature;
    }

    public void setProjectNature(String projectNature)
    {
        this.projectNature = projectNature;
    }

    public String getExtraData()
    {
        return extraData;
    }

    public void setExtraData(String extraData)
    {
        this.extraData = extraData;
    }

    public String getDelFlag()
    {
        return delFlag;
    }

    public void setDelFlag(String delFlag)
    {
        this.delFlag = delFlag;
    }

    public Long getRelatedProjectId()
    {
        return relatedProjectId;
    }

    public void setRelatedProjectId(Long relatedProjectId)
    {
        this.relatedProjectId = relatedProjectId;
    }

    public String getRelatedProjectCodeText()
    {
        return relatedProjectCodeText;
    }

    public void setRelatedProjectCodeText(String relatedProjectCodeText)
    {
        this.relatedProjectCodeText = relatedProjectCodeText;
    }

    public String getRelatedProjectCode()
    {
        return relatedProjectCode;
    }

    public void setRelatedProjectCode(String relatedProjectCode)
    {
        this.relatedProjectCode = relatedProjectCode;
    }

    public String getCategoryName()
    {
        return categoryName;
    }

    public void setCategoryName(String categoryName)
    {
        this.categoryName = categoryName;
    }

    public String getContractName()
    {
        return contractName;
    }

    public void setContractName(String contractName)
    {
        this.contractName = contractName;
    }

    public String getContractNo()
    {
        return contractNo;
    }

    public void setContractNo(String contractNo)
    {
        this.contractNo = contractNo;
    }

    public String getLeaderNames()
    {
        return leaderNames;
    }

    public void setLeaderNames(String leaderNames)
    {
        this.leaderNames = leaderNames;
    }

    public Long[] getLeaderIds()
    {
        return leaderIds;
    }

    public void setLeaderIds(Long[] leaderIds)
    {
        this.leaderIds = leaderIds;
    }

    public java.util.Date getAssignDate()
    {
        return assignDate;
    }

    public void setAssignDate(java.util.Date assignDate)
    {
        this.assignDate = assignDate;
    }

    public Integer getDurationRequire()
    {
        return durationRequire;
    }

    public void setDurationRequire(Integer durationRequire)
    {
        this.durationRequire = durationRequire;
    }

    public Integer getTotalDuration()
    {
        return totalDuration;
    }

    public void setTotalDuration(Integer totalDuration)
    {
        this.totalDuration = totalDuration;
    }

    public java.util.Date getCloseTime()
    {
        return closeTime;
    }

    public void setCloseTime(java.util.Date closeTime)
    {
        this.closeTime = closeTime;
    }

    public java.util.Date getPlanReportTime()
    {
        return planReportTime;
    }

    public void setPlanReportTime(java.util.Date planReportTime)
    {
        this.planReportTime = planReportTime;
    }

    public String getPayRemark()
    {
        return payRemark;
    }

    public void setPayRemark(String payRemark)
    {
        this.payRemark = payRemark;
    }

    public String getImportRemark()
    {
        return importRemark;
    }

    public void setImportRemark(String importRemark)
    {
        this.importRemark = importRemark;
    }

    public java.util.Date getImportTaskAssignDate()
    {
        return importTaskAssignDate;
    }

    public void setImportTaskAssignDate(java.util.Date importTaskAssignDate)
    {
        this.importTaskAssignDate = importTaskAssignDate;
    }

    public java.util.Date getImportTaskFinishDate()
    {
        return importTaskFinishDate;
    }

    public void setImportTaskFinishDate(java.util.Date importTaskFinishDate)
    {
        this.importTaskFinishDate = importTaskFinishDate;
    }

    public Integer getImportTaskDuration()
    {
        return importTaskDuration;
    }

    public void setImportTaskDuration(Integer importTaskDuration)
    {
        this.importTaskDuration = importTaskDuration;
    }

    public BigDecimal getFirstPaymentAmount() { return firstPaymentAmount; }
    public void setFirstPaymentAmount(BigDecimal firstPaymentAmount) { this.firstPaymentAmount = firstPaymentAmount; }
    public Date getFirstPaymentTime() { return firstPaymentTime; }
    public void setFirstPaymentTime(Date firstPaymentTime) { this.firstPaymentTime = firstPaymentTime; }
    public String getFirstPaymentUnit() { return firstPaymentUnit; }
    public void setFirstPaymentUnit(String firstPaymentUnit) { this.firstPaymentUnit = firstPaymentUnit; }
    public String getFirstPaymentMethod() { return firstPaymentMethod; }
    public void setFirstPaymentMethod(String firstPaymentMethod) { this.firstPaymentMethod = firstPaymentMethod; }

    public String getKeyword()
    {
        return keyword;
    }

    public void setKeyword(String keyword)
    {
        this.keyword = keyword;
    }

    public Long getLeaderId()
    {
        return leaderId;
    }

    public void setLeaderId(Long leaderId)
    {
        this.leaderId = leaderId;
    }

    public String getAssignDateBegin()
    {
        return assignDateBegin;
    }

    public void setAssignDateBegin(String assignDateBegin)
    {
        this.assignDateBegin = assignDateBegin;
    }

    public String getAssignDateEnd()
    {
        return assignDateEnd;
    }

    public void setAssignDateEnd(String assignDateEnd)
    {
        this.assignDateEnd = assignDateEnd;
    }

    public String getWorkloadEntry()
    {
        return workloadEntry;
    }

    public void setWorkloadEntry(String workloadEntry)
    {
        this.workloadEntry = workloadEntry;
    }

    public String getPaymentEntry()
    {
        return paymentEntry;
    }

    public void setPaymentEntry(String paymentEntry)
    {
        this.paymentEntry = paymentEntry;
    }

    public String getInvoiceUnpaid()
    {
        return invoiceUnpaid;
    }

    public void setInvoiceUnpaid(String invoiceUnpaid)
    {
        this.invoiceUnpaid = invoiceUnpaid;
    }

    public String getLineSetUnverified()
    {
        return lineSetUnverified;
    }

    public void setLineSetUnverified(String lineSetUnverified)
    {
        this.lineSetUnverified = lineSetUnverified;
    }

    public String getLineSetVerified()
    {
        return lineSetVerified;
    }

    public void setLineSetVerified(String lineSetVerified)
    {
        this.lineSetVerified = lineSetVerified;
    }

    public String getRelatedLineSetCode()
    {
        return relatedLineSetCode;
    }

    public void setRelatedLineSetCode(String relatedLineSetCode)
    {
        this.relatedLineSetCode = relatedLineSetCode;
    }

    public String getContractStatus()
    {
        return contractStatus;
    }

    public void setContractStatus(String contractStatus)
    {
        this.contractStatus = contractStatus;
    }

    public String getOverdue()
    {
        return overdue;
    }

    public void setOverdue(String overdue)
    {
        this.overdue = overdue;
    }

    public String getCloseDateBegin()
    {
        return closeDateBegin;
    }

    public void setCloseDateBegin(String closeDateBegin)
    {
        this.closeDateBegin = closeDateBegin;
    }

    public String getCloseDateEnd()
    {
        return closeDateEnd;
    }

    public void setCloseDateEnd(String closeDateEnd)
    {
        this.closeDateEnd = closeDateEnd;
    }

    public String getPlanReportTimeBegin()
    {
        return planReportTimeBegin;
    }

    public void setPlanReportTimeBegin(String planReportTimeBegin)
    {
        this.planReportTimeBegin = planReportTimeBegin;
    }

    public String getPlanReportTimeEnd()
    {
        return planReportTimeEnd;
    }

    public void setPlanReportTimeEnd(String planReportTimeEnd)
    {
        this.planReportTimeEnd = planReportTimeEnd;
    }

    public String getPayTimeBegin()
    {
        return payTimeBegin;
    }

    public void setPayTimeBegin(String payTimeBegin)
    {
        this.payTimeBegin = payTimeBegin;
    }

    public String getPayTimeEnd()
    {
        return payTimeEnd;
    }

    public void setPayTimeEnd(String payTimeEnd)
    {
        this.payTimeEnd = payTimeEnd;
    }

    public BigDecimal getContractAmount()
    {
        return contractAmount;
    }

    public void setContractAmount(BigDecimal contractAmount)
    {
        this.contractAmount = contractAmount;
    }

    public BigDecimal getInternalOutput()
    {
        return internalOutput;
    }

    public void setInternalOutput(BigDecimal internalOutput)
    {
        this.internalOutput = internalOutput;
    }

    public BigDecimal getExternalOutput()
    {
        return externalOutput;
    }

    public void setExternalOutput(BigDecimal externalOutput)
    {
        this.externalOutput = externalOutput;
    }

    public Integer getOverdueDays()
    {
        return overdueDays;
    }

    public void setOverdueDays(Integer overdueDays)
    {
        this.overdueDays = overdueDays;
    }

    public String getNewDateBegin()
    {
        return newDateBegin;
    }

    public void setNewDateBegin(String newDateBegin)
    {
        this.newDateBegin = newDateBegin;
    }

    public String getNewDateEnd()
    {
        return newDateEnd;
    }

    public void setNewDateEnd(String newDateEnd)
    {
        this.newDateEnd = newDateEnd;
    }

    public Long[] getProjectCategoryIds()
    {
        return projectCategoryIds;
    }

    public void setProjectCategoryIds(Long[] projectCategoryIds)
    {
        this.projectCategoryIds = projectCategoryIds;
    }

    public String getCategoryIncludeNull()
    {
        return categoryIncludeNull;
    }

    public void setCategoryIncludeNull(String categoryIncludeNull)
    {
        this.categoryIncludeNull = categoryIncludeNull;
    }

    public String getOutputOrder()
    {
        return outputOrder;
    }

    public void setOutputOrder(String outputOrder)
    {
        this.outputOrder = outputOrder;
    }

    @Override
    public String toString() {
        return new ToStringBuilder(this, ToStringStyle.MULTI_LINE_STYLE)
            .append("id", getId())
            .append("projectCode", getProjectCode())
            .append("projectName", getProjectName())
            .append("engineeringProject", getEngineeringProject())
            .append("projectCategoryId", getProjectCategoryId())
            .append("clientUnit", getClientUnit())
            .append("contactName", getContactName())
            .append("contactPhone", getContactPhone())
            .append("projectLocation", getProjectLocation())
            .append("contractId", getContractId())
            .append("dataSource", getDataSource())
            .append("status", getStatus())
            .append("projectNature", getProjectNature())
            .append("extraData", getExtraData())
            .append("delFlag", getDelFlag())
            .append("relatedProjectId", getRelatedProjectId())
            .append("relatedProjectCodeText", getRelatedProjectCodeText())
            .append("createBy", getCreateBy())
            .append("createTime", getCreateTime())
            .append("updateBy", getUpdateBy())
            .append("updateTime", getUpdateTime())
            .append("remark", getRemark())
            .append("importRemark", getImportRemark())
            .append("assignDate", getAssignDate())
            .append("durationRequire", getDurationRequire())
            .append("totalDuration", getTotalDuration())
            .append("closeTime", getCloseTime())
            .append("planReportTime", getPlanReportTime())
            .append("payRemark", getPayRemark())
            .append("importTaskAssignDate", getImportTaskAssignDate())
            .append("importTaskFinishDate", getImportTaskFinishDate())
            .append("importTaskDuration", getImportTaskDuration())
            .append("firstPaymentAmount", getFirstPaymentAmount())
            .append("firstPaymentTime", getFirstPaymentTime())
            .append("firstPaymentUnit", getFirstPaymentUnit())
            .toString();
    }
}
