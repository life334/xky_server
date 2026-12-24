-- 45 结算录入待办排除规则（验线类项目无需录入结算）
-- 仅跳过项目办结时给 role-product 派发的「录入费用结算」待办；
-- 其它角色待办（资料登记）与「项目已办结」消息不受影响。
-- 判定按类别名称关键词动态匹配当前环境的 proj_category.id，不硬编码任何环境 ID。
-- 本脚本可选：不执行时代码使用相同默认关键词「验线」。

begin;

-- 清理旧版本误写入的环境特定类别 ID 配置（若存在）
delete from sys_config where config_key = 'notify.settle.exclude.category_ids';

insert into sys_config (config_id, config_name, config_key, config_value, config_type, create_by, create_time, remark)
select (select coalesce(max(config_id), 0) + 1 from sys_config),
       '结算录入待办排除-类别名关键词', 'notify.settle.exclude.category_name_keyword', '验线', 'Y', 'admin', now(),
       '项目类别名称包含该关键词时跳过结算录入待办；类别ID按当前库 proj_category 动态解析'
 where not exists (select 1 from sys_config where config_key = 'notify.settle.exclude.category_name_keyword');

commit;
