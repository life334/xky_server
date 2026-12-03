package com.xakcch.project.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;
import com.xakcch.project.domain.ProjCollectionLog;

/**
 * 回款管理 数据层
 *
 * @author liuyonghui
 */
public interface ProjCollectionMapper
{
    /**
     * 回款台账列表（已办结+未结清，项目维度一行一项目）
     */
    public List<Map<String, Object>> selectCollectionList(Map<String, Object> params);

    /**
     * 催款清单导出（可选字段）：与 selectCollectionList 同口径（collectionBase + collectionFilter），
     * 另带出合同 / 项目类别 / 负责人等展示列；一行一项目，按「客户分组 + 组内账龄降序」排序。
     */
    public List<Map<String, Object>> selectCollectionExportList(Map<String, Object> params);

    /**
     * 客户聚合视图（同一客户多个欠款项目聚合一行）
     */
    public List<Map<String, Object>> selectClientCollectionList(Map<String, Object> params);

    /**
     * 统计卡（待回款项目数/总额、超账期数、待结算数）
     * ⚠️ 口径随列表筛选联动：params 与 selectCollectionList 同一套筛选条件
     */
    public Map<String, Object> selectCollectionStats(Map<String, Object> params);

    /**
     * 到账窗口统计（当前窗口 / 对比窗口 到账净额，退款负冲）
     *
     * @param params 列表筛选条件 + curBegin/curEnd（当前窗口）+ prevBegin/prevEnd（对比窗口）
     */
    public Map<String, Object> selectReceivedStats(Map<String, Object> params);

    /**
     * 指令性任务卡：当前筛选条件下「指令性任务」项目的外部产值合计 + 项目数
     * （= 从全量外部产值改道出来、不计入应收的那部分）
     *
     * @param params 与 selectCollectionList 同一套筛选条件
     */
    public Map<String, Object> selectMandateExternalStats(Map<String, Object> params);

    /**
     * 待结算提醒列表（已办结但无外部产值的项目）
     */
    public List<Map<String, Object>> selectUnsettledList(Map<String, Object> params);

    /**
     * 到账明细（下钻：与到账汇总同一驱动与筛选条件；dimension 默认 payTime）
     */
    public List<Map<String, Object>> selectReceivedDetail(Map<String, Object> params);

    /**
     * 到账明细导出（一项目一行）：与 selectReceivedDetail 同口径，按项目聚合笔级列为多行文本
     */
    public List<Map<String, Object>> selectPaymentProjectExportList(Map<String, Object> params);

    /**
     * 到账合计（到账金额 / 退款金额 / 净额 / 笔数）
     */
    public Map<String, Object> selectPaymentSummary(Map<String, Object> params);

    /**
     * 到账分组明细（按维度分组：月/季/年/客户/负责人/付款类型/项目类别）
     */
    public List<Map<String, Object>> selectPaymentSummaryGroups(Map<String, Object> params);

    /**
     * 按项目查询催收记录（时间倒序）
     */
    public List<ProjCollectionLog> selectLogListByProjectId(Long projectId);

    /**
     * 新增催收记录
     */
    public int insertLog(ProjCollectionLog log);

    /**
     * 批量删除催收记录（逻辑删除）
     */
    public int deleteLogByIds(@Param("ids") Long[] ids, @Param("updateBy") String updateBy);

    /**
     * 逻辑删除某项目的全部催收记录（删除项目时级联清理）
     *
     * @param projectId 项目ID
     * @return 结果
     */
    public int deleteLogsByProjectId(Long projectId);

    /**
     * 逻辑删除指定项目ID数组下的全部催收记录（批量删除项目时级联清理）
     *
     * @param projectIds 项目ID数组
     * @return 结果
     */
    public int deleteLogsByProjectIds(@Param("projectIds") Long[] projectIds);
}
