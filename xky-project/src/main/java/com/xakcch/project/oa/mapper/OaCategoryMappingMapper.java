package com.xakcch.project.oa.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import com.xakcch.project.oa.domain.OaCategoryMapping;
import com.xakcch.project.oa.domain.OaUnmappedCategory;

/** OA 类别映射及存量回填数据层。 */
@Mapper
public interface OaCategoryMappingMapper
{
    /**
     * 从 extra_data 提取 OA 原始类别名。
     * 优先取新同步写入的 oaOriginalCategory；兼容存量数据的 oaNamedFields.项目类别 与 engineering_project。
     */
    String OA_CATEGORY_EXPR = "coalesce("
            + "nullif(btrim(p.extra_data ->> 'oaOriginalCategory'), ''), "
            + "nullif(btrim(p.extra_data -> 'oaNamedFields' ->> '项目类别'), ''), "
            + "btrim(coalesce(p.engineering_project, '')))";

    @Select("select m.id, m.oa_category_name as \"oaCategoryName\", m.category_id as \"categoryId\", "
            + "c.name as \"categoryName\", m.remark, m.create_by as \"createBy\", "
            + "m.create_time as \"createTime\", m.update_by as \"updateBy\", m.update_time as \"updateTime\" "
            + "from oa_category_mapping m left join proj_category c on c.id = m.category_id "
            + "where btrim(m.oa_category_name) = btrim(#{name}) limit 1")
    OaCategoryMapping selectByOaName(@Param("name") String name);

    @Select("select id from proj_category where id = #{id} and del_flag = '0' limit 1")
    Long selectValidCategoryId(@Param("id") Long id);

    @Select("select m.id, m.oa_category_name as \"oaCategoryName\", m.category_id as \"categoryId\", "
            + "c.name as \"categoryName\", m.remark, m.create_by as \"createBy\", "
            + "m.create_time as \"createTime\", m.update_by as \"updateBy\", m.update_time as \"updateTime\" "
            + "from oa_category_mapping m left join proj_category c on c.id = m.category_id "
            + "order by m.id desc")
    List<OaCategoryMapping> selectList();

    @Insert("insert into oa_category_mapping(oa_category_name, category_id, remark, create_by, create_time) "
            + "values(#{oaCategoryName}, #{categoryId}, #{remark}, #{createBy}, now())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertMapping(OaCategoryMapping mapping);

    @Update("update oa_category_mapping set category_id = #{categoryId}, remark = #{remark}, "
            + "update_by = #{updateBy}, update_time = now() where id = #{id}")
    int updateMapping(OaCategoryMapping mapping);

    @Delete("delete from oa_category_mapping where id = #{id}")
    int deleteMapping(@Param("id") Long id);

    /** 已同步但既未挂类别、也未配置映射的 OA 类别名统计（按 OA 原始类别名口径）。 */
    @Select("select " + OA_CATEGORY_EXPR + " as \"oaCategoryName\", count(*) as \"projectCount\" "
            + "from proj_project p "
            + "where p.del_flag = '0' and p.data_source = 'oa' and p.project_category_id is null "
            + "and nullif(" + OA_CATEGORY_EXPR + ", '') is not null "
            + "and not exists (select 1 from oa_category_mapping m "
            + "  where btrim(m.oa_category_name) = " + OA_CATEGORY_EXPR + ") "
            + "group by " + OA_CATEGORY_EXPR + " order by count(*) desc")
    List<OaUnmappedCategory> selectUnmappedCategories();

    /** 已配置映射、但类别ID或文本名尚未与映射一致的 OA 项目数量（含修改映射后需重填的项目）。 */
    @Select("select count(*) from proj_project p "
            + "join oa_category_mapping m on btrim(m.oa_category_name) = " + OA_CATEGORY_EXPR + " "
            + "join proj_category c on c.id = m.category_id and c.del_flag = '0' "
            + "where p.del_flag = '0' and p.data_source = 'oa' "
            + "and (p.project_category_id is distinct from m.category_id "
            + "  or btrim(coalesce(p.engineering_project, '')) is distinct from btrim(c.name))")
    int countPendingBackfill();

    /**
     * 按映射表批量回填已有 OA 项目：同时写入 project_category_id 与 engineering_project（系统类别规范名），
     * 保证与手工录入项目「两列字面一致」；修改映射后可再次执行以重新回填。
     */
    @Update("update proj_project p set project_category_id = m.category_id, "
            + "engineering_project = c.name, update_time = now() "
            + "from oa_category_mapping m "
            + "join proj_category c on c.id = m.category_id and c.del_flag = '0' "
            + "where p.del_flag = '0' and p.data_source = 'oa' "
            + "and btrim(m.oa_category_name) = " + OA_CATEGORY_EXPR + " "
            + "and (p.project_category_id is distinct from m.category_id "
            + "  or btrim(coalesce(p.engineering_project, '')) is distinct from btrim(c.name))")
    int backfillByMapping();
}
