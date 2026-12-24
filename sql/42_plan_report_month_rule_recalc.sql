-- ============================================================
-- sql/42：拟上报时间（proj_payment.plan_report_month）按规则全量重算
-- 2026-12-23 规则更新：预付款拟上报时间「非空即人工」，任何重算不得覆盖；
-- 仅预付款为空时，才按「已办结且预付款 ≥ 外产取办结年月 / 否则同步尾款月份」处理。
-- 尾款保持原自动推导逻辑（现值非空且 ≠ 到账年月视为手工值）。
-- other 进度款笔、refund 退款笔不参与重算。
-- ⚠️ 本脚本会重建备份表并全量重算，执行前确认影响范围；日常保存由后端 resolver 负责。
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
           (select pm.plan_report_month
            from proj_payment pm
            where pm.project_id = p.id and pm.payment_type = 'final' and pm.del_flag = '0'
            limit 1) as final_plan_month,
           (select pm.pay_time
            from proj_payment pm
            where pm.project_id = p.id and pm.payment_type = 'final' and pm.del_flag = '0'
            limit 1) as final_pay
    from proj_project p
    where p.del_flag = '0'
),
base_target as (
    select id,
           status,
           close_month,
           ext_out,
           coalesce(adv_amt, 0) as adv_amt,
           final_plan_month,
           case
               when status in ('closed', 'archived')
                    and ext_out > 0
                    and coalesce(adv_amt, 0) < ext_out
                   then to_char(final_pay, 'YYYY-MM')
               else null
           end as final_target
    from proj
),
target as (
    select id,
           final_target,
           case
               when status in ('closed', 'archived')
                    and ext_out > 0
                    and adv_amt >= ext_out
                   then close_month
               else coalesce(nullif(btrim(final_plan_month), ''), final_target)
           end as advance_target
    from base_target
)
update proj_payment pm
set plan_report_month = case
                             when pm.payment_type = 'advance' then t.advance_target
                             else t.final_target
                         end,
    update_by = 'sql42-recalc',
    update_time = now()
from target t
where pm.project_id = t.id
  and pm.del_flag = '0'
  and pm.payment_type in ('advance', 'final')
  -- 预付款非空即人工：全部跳过；尾款保留原手工值保护
  and (
      (pm.payment_type = 'advance' and nullif(btrim(pm.plan_report_month), '') is null)
      or
      (pm.payment_type = 'final' and not (
          nullif(btrim(pm.plan_report_month), '') is not null
          and btrim(pm.plan_report_month) <> to_char(pm.pay_time, 'YYYY-MM')
      ))
  )
  -- 只更新有变化的行（幂等 + 减少写放大）
  and (case
           when pm.payment_type = 'advance' then t.advance_target
           else t.final_target
       end) is distinct from pm.plan_report_month;

-- 3) 执行后核对（分布速览，可自行执行）
-- select pm.payment_type, pm.plan_report_month, count(*)
-- from proj_payment pm
-- where pm.del_flag = '0' and pm.payment_type in ('advance', 'final')
-- group by 1, 2 order by 1, 2 nulls first;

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
