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
    @Select("select id, oa_category_name as \"oaCategoryName\", category_id as \"categoryId\", "
            + "remark, create_by as \"createBy\", create_time as \"createTime\", "
            + "update_by as \"updateBy\", update_time as \"updateTime\" "
            + "from oa_category_mapping where btrim(oa_category_name) = btrim(#{name}) limit 1")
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

    /** 已同步但既未挂类别、也未配置映射的 OA 类别名统计。 */
    @Select("select btrim(p.engineering_project) as \"oaCategoryName\", count(*) as \"projectCount\" "
            + "from proj_project p "
            + "where p.del_flag = '0' and p.data_source = 'oa' and p.project_category_id is null "
            + "and nullif(btrim(coalesce(p.engineering_project, '')), '') is not null "
            + "and not exists (select 1 from oa_category_mapping m "
            + "  where btrim(m.oa_category_name) = btrim(p.engineering_project)) "
            + "group by btrim(p.engineering_project) order by count(*) desc")
    List<OaUnmappedCategory> selectUnmappedCategories();

    /** 已配置映射、但尚未回填类别ID的 OA 项目数量。 */
    @Select("select count(*) from proj_project p join oa_category_mapping m "
            + "on btrim(m.oa_category_name) = btrim(coalesce(p.engineering_project, '')) "
            + "where p.del_flag = '0' and p.data_source = 'oa' and p.project_category_id is null "
            + "and exists (select 1 from proj_category c where c.id = m.category_id and c.del_flag = '0')")
    int countPendingBackfill();

    /** 按映射表批量回填已有 OA 项目的 project_category_id。 */
    @Update("update proj_project p set project_category_id = m.category_id, update_time = now() "
            + "from oa_category_mapping m "
            + "where p.del_flag = '0' and p.data_source = 'oa' and p.project_category_id is null "
            + "and btrim(coalesce(p.engineering_project, '')) = btrim(m.oa_category_name) "
            + "and exists (select 1 from proj_category c where c.id = m.category_id and c.del_flag = '0')")
    int backfillByMapping();
}
