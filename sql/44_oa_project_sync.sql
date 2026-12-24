-- 44_oa_project_sync.sql
-- OA 项目自动同步：同步批次、同步明细、项目编号唯一索引、OA 来源字典与按钮权限。
-- 幂等：可重复执行。

begin;

create table if not exists oa_sync_batch
(
    id               bigserial primary key,
    trigger_type     varchar(20)  not null default 'manual',
    status           varchar(20)  not null default 'RUNNING',
    dry_run          boolean      not null default true,
    date_from        date,
    date_to          date,
    total_candidates integer      not null default 0,
    inserted_count   integer      not null default 0,
    skipped_count    integer      not null default 0,
    failed_count     integer      not null default 0,
    message          text,
    start_time       timestamp    not null default now(),
    end_time         timestamp
);

create table if not exists oa_sync_item
(
    id           bigserial primary key,
    batch_id     bigint       not null,
    oa_data_id   varchar(64),
    project_code varchar(64),
    project_name varchar(500),
    status       varchar(20)  not null,
    message      text,
    create_time  timestamp    not null default now()
);

create index if not exists idx_oa_sync_batch_status_time on oa_sync_batch(status, id desc);
create index if not exists idx_oa_sync_item_batch on oa_sync_item(batch_id, id desc);
create index if not exists idx_oa_sync_item_code on oa_sync_item(project_code);

comment on table oa_sync_batch is 'OA 项目同步批次';
comment on table oa_sync_item is 'OA 项目同步明细';

-- 项目编号唯一索引：防止定时任务与人工录入并发造成重复项目。
-- 若历史数据已存在重复，则不创建索引并给出提示，先人工清理重复数据。
do $$
begin
    if exists (select 1 from proj_project where del_flag = '0' group by project_code having count(*) > 1) then
        raise notice '[skip] proj_project 存在重复工程编号，未创建唯一索引，请先清理重复数据';
    else
        create unique index if not exists uk_proj_project_code_active
            on proj_project(project_code) where del_flag = '0';
    end if;
end $$;

-- 项目来源字典增加 OA 同步。
insert into sys_dict_data(dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, remark)
select 3, 'OA 同步', 'oa', 'proj_project_source', '', 'success', 'N', '0', 'admin', now(), '从 OA 自动同步'
where not exists (select 1 from sys_dict_data where dict_type = 'proj_project_source' and dict_value = 'oa');

-- 项目列表按钮权限：OA 同步。
do $$
declare
    v_parent_id bigint;
    v_menu_id bigint;
begin
    select menu_id into v_parent_id from sys_menu where component = 'project/project/index' order by menu_id limit 1;
    if v_parent_id is null then
        raise notice '[skip] 未找到项目列表菜单，OA 同步权限未创建';
        return;
    end if;

    if exists (select 1 from sys_menu where perms = 'project:project:oaSync') then
        raise notice '[skip] OA 同步权限已存在';
        return;
    end if;

    insert into sys_menu(menu_name, parent_id, order_num, path, component, route_name,
                         is_frame, is_cache, menu_type, visible, status, perms, icon,
                         create_by, create_time, remark)
    values ('OA 同步', v_parent_id, 20, '', '', '', 1, 0, 'F', '0', '0',
            'project:project:oaSync', '#', 'admin', now(), '从 OA 自动同步缺失项目')
    returning menu_id into v_menu_id;

    insert into sys_role_menu(role_id, menu_id)
    select distinct role_id, v_menu_id
      from sys_role_menu
     where menu_id = v_parent_id
       and not exists (select 1 from sys_role_menu rm where rm.role_id = sys_role_menu.role_id and rm.menu_id = v_menu_id);

    raise notice '[ok] OA 同步权限已创建，menu_id=%', v_menu_id;
end $$;

commit;
