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
 * <p>规则（用户确认版）：</p>
 * <ol>
 *   <li>项目未办结 → 拟上报时间默认<b>空</b>（真正的空，不再兜底为到账月份）；</li>
 *   <li>项目已办结且预付款金额 ≥ 项目外部产值金额（外产 &gt; 0）→ 预付款拟上报时间 = 办结日期【年月】；</li>
 *   <li>项目已办结且预付款金额 &lt; 外部产值 → 默认空；再次填写尾款到账时间后，
 *       尾款拟上报时间 = 尾款到账日期【年月】，同时自动给预付款赋同值。</li>
 * </ol>
 *
 * <p>边界约定（均已与用户确认）：</p>
 * <ul>
 *   <li>已办结但外部产值合计 = 0 → 拟上报时间空；</li>
 *   <li>已办结、预付款 &lt; 外产但尾款无到账时间 → 两笔都空（等尾款到账再触发重算）；</li>
 *   <li>办结日期（close_time）为空 → 视为无办结年月，目标为空；</li>
 *   <li>办结回退（closed/archived → ongoing）→ 目标为空；</li>
 *   <li>{@code other} 进度款笔 / {@code refund} 退款笔不参与重算，保持用户手工值；</li>
 *   <li><b>手工值保护（近似判定）</b>：现值非空且 ≠ 该笔 pay_time 的年月 → 视为手工填写，保留不覆盖。
 *       无标记列下的折中：手工填的值恰好等于到账年月会被重算覆盖（抽样实测未出现）。</li>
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

        String advanceTarget = null;
        String finalTarget = null;

        boolean finished = "closed".equals(project.getStatus()) || "archived".equals(project.getStatus());
        if (finished)
        {
            BigDecimal externalOutput = sumExternalOutput(workloadMapper.selectWorkloadsByProjectId(projectId));
            BigDecimal advanceAmount = (advance != null && advance.getAmount() != null)
                ? advance.getAmount() : BigDecimal.ZERO;

            if (externalOutput.compareTo(BigDecimal.ZERO) > 0)
            {
                if (advanceAmount.compareTo(externalOutput) >= 0)
                {
                    // 规则 2：预付款 ≥ 外部产值 → 办结日期年月
                    advanceTarget = monthOf(project.getCloseTime());
                }
                else
                {
                    // 规则 3：预付款 < 外部产值 → 尾款到账年月（两笔同值），尾款未到账则都空
                    String finalMonth = (finl != null) ? monthOf(finl.getPayTime()) : null;
                    advanceTarget = finalMonth;
                    finalTarget = finalMonth;
                }
            }
        }
        // 未办结 / 外产=0：目标保持 null（真正的空）

        apply(advance, advanceTarget);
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
