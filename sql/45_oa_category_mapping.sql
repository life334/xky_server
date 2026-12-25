-- 45_oa_category_mapping.sql
-- OA 类别映射：OA 类别中文名 -> 系统项目类别 ID，支持同步时自动挂接与存量回填。
-- 幂等：可重复执行。

begin;

create table if not exists oa_category_mapping
(
    id               bigserial primary key,
    oa_category_name varchar(200) not null,
    category_id      bigint       not null,
    remark           varchar(500),
    create_by        varchar(64),
    create_time      timestamp    not null default now(),
    update_by        varchar(64),
    update_time      timestamp
);

create unique index if not exists uk_oa_category_mapping_name
    on oa_category_mapping(oa_category_name);
create index if not exists idx_oa_category_mapping_category
    on oa_category_mapping(category_id);

comment on table oa_category_mapping is 'OA 类别映射';
comment on column oa_category_mapping.oa_category_name is 'OA 类别中文名';
comment on column oa_category_mapping.category_id is '系统项目类别ID（proj_category.id）';

commit;
