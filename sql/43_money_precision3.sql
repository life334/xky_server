-- =============================================================
-- 43、金额精度统一 2→3 位小数（2026-12-03）
-- 需求：工作量录入页的工作量、单价、起步量、金额（产值）支持小数点后 3 位
-- 说明：
--   * proj_workload.workload / internal_workload / external_workload / min_quantity
--     原本就是 numeric(12,4)，已支持 3 位，无需调整；
--   * 单价/产值三层回退链（手改 > 合同值 > 字典值）三张表一起放开到 3 位；
--   * ALTER COLUMN TYPE 只提升精度，存量 2 位数据无损，可重复执行（幂等）。
-- =============================================================

-- 工作量表：单价 ×2 + 产值 ×2（工作量/起步量列不动）
ALTER TABLE proj_workload         ALTER COLUMN unit_price      TYPE numeric(12,3);
ALTER TABLE proj_workload         ALTER COLUMN internal_price  TYPE numeric(12,3);
ALTER TABLE proj_workload         ALTER COLUMN external_price  TYPE numeric(12,3);
ALTER TABLE proj_workload         ALTER COLUMN internal_output TYPE numeric(12,3);
ALTER TABLE proj_workload         ALTER COLUMN external_output TYPE numeric(12,3);

-- 类别计费方式（字典默认价）
ALTER TABLE proj_category_billing ALTER COLUMN unit_price      TYPE numeric(12,3);

-- 合同单价
ALTER TABLE proj_contract_price   ALTER COLUMN price           TYPE numeric(12,3);
