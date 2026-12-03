-- ============================================================
-- sql/42：拟上报时间（proj_payment.plan_report_month）按规则全量重算
-- 需求 2026-11-23：赋值逻辑改善（三规则），存量数据重算（原 sql/38 把全部存量
-- 回填为到账年月，无手工值标记列，本次按「现值 ≠ 该笔到账年月 ⇒ 视为手工值」近似保护）。
--
-- 规则（与后端 PlanReportMonthResolver 完全一致）：
--   ① 项目未办结（status='ongoing'）→ 预付款/尾款拟上报时间 = NULL；
--   ② 已办结（closed/archived）且外部产值合计 > 0 且预付款金额 ≥ 外部产值
--      → 预付款拟上报时间 = 办结日期年月（close_time 的 YYYY-MM）；
--   ③ 已办结且预付款金额 < 外部产值
--      → 尾款有到账时间时：预付款与尾款同取尾款到账日期年月；否则 = NULL；
--   ④ 已办结但外部产值合计 = 0 → NULL；办结日期为空 → 目标 NULL。
--   不参与：other 进度款笔、refund 退款笔（保持原值）。
--   手工值保护：现值非空且 ≠ 该笔 pay_time 年月 → 不动（无标记列下的近似折中）。
--
-- 幂等：重复执行结果一致（只更新与目标值 distinct 的行）。
-- 可回退：执行前整表备份到 proj_payment_prm_bak_20261123，回退 SQL 见文件末尾。
-- ============================================================

-- 1) 备份（含重算前的原值，供回退）
drop table if exists proj_payment_prm_bak_20261123;
create table proj_payment_prm_bak_20261123 as
select pm.id,
       pm.project_id,
       pm.payment_type,
       pm.plan_report_month as old_value
from proj_payment pm
where pm.del_flag = '0'
  and pm.payment_type in ('advance', 'final');

-- 2) 全量重算（advance / final 两笔）
with proj as (
    select p.id,
           p.status,
           to_char(p.close_time, 'YYYY-MM') as close_month,
           coalesce((select sum(w.external_output)
                     from proj_workload w
                     where w.project_id = p.id), 0) as ext_out,
           (select pm.amount
            from proj_payment pm
            where pm.project_id = p.id and pm.payment_type = 'advance' and pm.del_flag = '0'
            limit 1) as adv_amt,
           (select pm.pay_time
            from proj_payment pm
            where pm.project_id = p.id and pm.payment_type = 'final' and pm.del_flag = '0'
            limit 1) as final_pay
    from proj_project p
    where p.del_flag = '0'
),
target as (
    select id,
           case
               when status in ('closed', 'archived')
                    and ext_out > 0
                    and coalesce(adv_amt, 0) >= ext_out
                   then close_month
               when status in ('closed', 'archived')
                    and ext_out > 0
                    and coalesce(adv_amt, 0) < ext_out
                    and final_pay is not null
                   then to_char(final_pay, 'YYYY-MM')
               else null
           end as target_month
    from proj
)
update proj_payment pm
set plan_report_month = t.target_month,
    update_by = 'sql42-recalc',
    update_time = now()
from target t
where pm.project_id = t.id
  and pm.del_flag = '0'
  and pm.payment_type in ('advance', 'final')
  -- 手工值保护：现值非空且 ≠ 该笔到账年月 → 跳过（该笔无到账时间时视为手工值，同样跳过）
  and not (
      nullif(btrim(pm.plan_report_month), '') is not null
      and btrim(pm.plan_report_month) <> to_char(pm.pay_time, 'YYYY-MM')
  )
  -- 只更新有变化的行（幂等 + 减少写放大）
  and t.target_month is distinct from pm.plan_report_month;

-- 3) 执行后核对（分布速览，可自行执行）
-- select t.target_month, count(*)
-- from (
--     select pm.id,
--            case
--                when pm.payment_type = 'advance' and nullif(btrim(pm.plan_report_month), '') is not null
--                     and btrim(pm.plan_report_month) <> to_char(pm.pay_time, 'YYYY-MM') then 'manual-kept'
--                else pm.plan_report_month
--            end as target_month
--     from proj_payment pm
--     where pm.del_flag = '0' and pm.payment_type in ('advance', 'final')
-- ) t
-- group by 1 order by 1 nulls first;

-- ============================================================
-- 回退 SQL（如需恢复到执行前状态）：
--
-- update proj_payment pm
-- set plan_report_month = bak.old_value,
--     update_by = 'sql42-rollback',
--     update_time = now()
-- from proj_payment_prm_bak_20261123 bak
-- where pm.id = bak.id
--   and bak.old_value is distinct from pm.plan_report_month;
--
-- drop table if exists proj_payment_prm_bak_20261123;
-- ============================================================
