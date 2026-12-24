package com.xakcch.project.report;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;
import java.util.Objects;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.xakcch.common.utils.DateUtils;
import com.xakcch.common.utils.StringUtils;
import com.xakcch.project.domain.ProjPayment;
import com.xakcch.project.domain.ProjProject;
import com.xakcch.project.domain.ProjWorkload;
import com.xakcch.project.mapper.ProjPaymentMapper;
import com.xakcch.project.mapper.ProjProjectMapper;
import com.xakcch.project.mapper.ProjWorkloadMapper;

/**
 * 拟上报时间（{@code proj_payment.plan_report_month}）按规则推导的<b>唯一收口</b>（需求 2026-11-23）。
 *
 * <p>规则（2026-12-23 用户重新确认）：</p>
 * <ol>
 *   <li><b>预付款拟上报时间非空即人工填写</b>：原样保留，任何重算不得覆盖或清空；</li>
 *   <li>预付款为空且已办结、预付款金额 ≥ 项目外部产值金额（外产 &gt; 0）
 *       → 自动取办结日期【年月】（优先于尾款同步）；</li>
 *   <li>预付款为空且尾款拟上报时间非空 → 同步尾款月份给预付款（不区分项目是否办结）；</li>
 *   <li>预付款为空且不满足上述条件 → 保持空。</li>
 * </ol>
 *
 * <p>尾款保持原自动推导逻辑：已办结、外产 &gt; 0 且预付款 &lt; 外产时，
 * 尾款拟上报时间取尾款到账日期【年月】；尾款现值非空且不等于到账年月时仍按手工值保护。</p>
 *
 * <p>边界约定：</p>
 * <ul>
 *   <li>前端只回显和原样提交，不自动给拟上报时间赋值；</li>
 *   <li>{@code other} 进度款笔 / {@code refund} 退款笔不参与重算；</li>
 *   <li>规则 2/3 自动写入预付款后，该值即非空，后续按人工值保留，不再自动更新。</li>
 * </ul>
 *
 * <p>调用方（重算触发点）：费用结算 {@code save()/savePayment()/saveWorkload()}、
 * 项目新增/修改（{@code insertProject/updateProject}，含办结与 saveFirstPayment）。
 * 每次保存后对整个项目全量重算一次，落库为实值，避免查询时动态计算导致口径分裂。</p>
 */
@Component
public class PlanReportMonthResolver
{
    @Autowired
    private ProjProjectMapper projectMapper;

    @Autowired
    private ProjWorkloadMapper workloadMapper;

    @Autowired
    private ProjPaymentMapper paymentMapper;

    /**
     * 对单个项目按规则重算拟上报时间并落库。
     *
     * @param projectId 项目ID
     */
    public void recalc(Long projectId)
    {
        if (projectId == null)
        {
            return;
        }
        ProjProject project = projectMapper.selectProjectById(projectId);
        if (project == null || !"0".equals(project.getDelFlag()))
        {
            return;
        }

        List<ProjPayment> payments = paymentMapper.selectPaymentsByProjectId(projectId);
        ProjPayment advance = null;
        ProjPayment finl = null;
        for (ProjPayment pm : payments)
        {
            if ("advance".equals(pm.getPaymentType()))
            {
                advance = pm;
            }
            else if ("final".equals(pm.getPaymentType()))
            {
                finl = pm;
            }
        }
        // 无预付款且无尾款笔：无可推导对象（other/refund 不参与），直接返回
        if (advance == null && finl == null)
        {
            return;
        }

        String finalTarget = null;
        boolean finished = "closed".equals(project.getStatus()) || "archived".equals(project.getStatus());
        BigDecimal externalOutput = finished
                ? sumExternalOutput(workloadMapper.selectWorkloadsByProjectId(projectId)) : BigDecimal.ZERO;
        BigDecimal advanceAmount = (advance != null && advance.getAmount() != null)
                ? advance.getAmount() : BigDecimal.ZERO;

        if (finished && externalOutput.compareTo(BigDecimal.ZERO) > 0
                && advanceAmount.compareTo(externalOutput) < 0)
        {
            // 尾款保持原逻辑：预付款 < 外产时，尾款取尾款到账年月
            finalTarget = (finl != null) ? monthOf(finl.getPayTime()) : null;
        }

        // 尾款最终生效值：现有人工值优先，否则用本次自动推导值。
        // 规则 3 同步的是「尾款拟上报时间」，不再直接取尾款到账年月。
        String finalPlanMonth = StringUtils.isBlank(finl == null ? null : finl.getPlanReportMonth())
                ? finalTarget : finl.getPlanReportMonth().trim();

        String advanceTarget = null;
        if (finished && externalOutput.compareTo(BigDecimal.ZERO) > 0
                && advanceAmount.compareTo(externalOutput) >= 0)
        {
            // 规则 2：预付款为空且已办结、预付款 ≥ 外产 → 办结日期年月（优先于尾款同步）
            advanceTarget = monthOf(project.getCloseTime());
        }
        else if (StringUtils.isNotBlank(finalPlanMonth))
        {
            // 规则 3：预付款为空且尾款拟上报时间非空 → 同步尾款（不区分办结状态）
            advanceTarget = finalPlanMonth;
        }

        // 规则 1：预付款非空即人工填写，绝对保留，不再做近似判定。
        if (advance == null || StringUtils.isBlank(advance.getPlanReportMonth()))
        {
            apply(advance, advanceTarget);
        }
        if (finl != null && finl != advance)
        {
            apply(finl, finalTarget);
        }
    }

    /** 外部产值合计（结算页口径：sum(external_output)，不剔除指令性项目） */
    private BigDecimal sumExternalOutput(List<ProjWorkload> workloads)
    {
        BigDecimal total = BigDecimal.ZERO;
        if (workloads != null)
        {
            for (ProjWorkload w : workloads)
            {
                if (w.getExternalOutput() != null)
                {
                    total = total.add(w.getExternalOutput());
                }
            }
        }
        return total;
    }

    /**
     * 按目标值落库一笔付款的拟上报时间（带手工值保护与无变化短路）。
     */
    private void apply(ProjPayment pm, String target)
    {
        if (pm == null || pm.getId() == null)
        {
            return;
        }
        String current = pm.getPlanReportMonth();
        if (StringUtils.isNotBlank(current))
        {
            String payMonth = monthOf(pm.getPayTime());
            // 现值 ≠ 该笔到账年月（或该笔无到账时间）→ 视为手工值，保留
            boolean manual = (payMonth == null) || !current.trim().equals(payMonth);
            if (manual)
            {
                return;
            }
        }
        String newMonth = StringUtils.isBlank(target) ? null : target.trim();
        String normalizedCurrent = StringUtils.isBlank(current) ? null : current.trim();
        if (Objects.equals(normalizedCurrent, newMonth))
        {
            return;
        }
        paymentMapper.updatePlanReportMonth(pm.getId(), newMonth);
    }

    /** 日期 → yyyy-MM 文本；空返回 null */
    private String monthOf(Date date)
    {
        return date == null ? null : DateUtils.parseDateToStr("yyyy-MM", date);
    }
}
