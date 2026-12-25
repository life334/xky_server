package com.xakcch.project.oa.mapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import com.xakcch.project.oa.domain.OaSyncBatch;
import com.xakcch.project.oa.domain.OaSyncItem;

@Mapper
public interface OaSyncMapper
{
    @Insert("insert into oa_sync_batch(trigger_type,status,dry_run,date_from,date_to,start_time) "
            + "values(#{triggerType},'RUNNING',#{dryRun},#{dateFrom},#{dateTo},#{startTime})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertBatch(OaSyncBatch batch);

    @Update("update oa_sync_batch set status=#{status},total_candidates=#{totalCandidates},"
            + "inserted_count=#{insertedCount},skipped_count=#{skippedCount},failed_count=#{failedCount},"
            + "message=#{message},end_time=#{endTime} where id=#{id}")
    int updateBatchResult(OaSyncBatch batch);

    @Update("update oa_sync_batch set status='FAILED',message=#{message},end_time=now() "
            + "where id=#{id} and status='RUNNING'")
    int markBatchFailed(@Param("id") Long id, @Param("message") String message);

    @Update("update oa_sync_batch set total_candidates=#{totalCandidates},inserted_count=#{insertedCount},"
            + "skipped_count=#{skippedCount},failed_count=#{failedCount},message=#{message} "
            + "where id=#{id} and status='RUNNING'")
    int updateBatchProgress(OaSyncBatch batch);

    @Select("select id,trigger_type as \"triggerType\",status,dry_run as \"dryRun\","
            + "date_from as \"dateFrom\",date_to as \"dateTo\",total_candidates as \"totalCandidates\","
            + "inserted_count as \"insertedCount\",skipped_count as \"skippedCount\",failed_count as \"failedCount\","
            + "message,start_time as \"startTime\",end_time as \"endTime\" "
            + "from oa_sync_batch order by id desc limit 1")
    OaSyncBatch selectLatestBatch();

    @Select({"<script>",
            "select id,trigger_type as \"triggerType\",status,dry_run as \"dryRun\",",
            "date_from as \"dateFrom\",date_to as \"dateTo\",total_candidates as \"totalCandidates\",",
            "inserted_count as \"insertedCount\",skipped_count as \"skippedCount\",failed_count as \"failedCount\",",
            "message,start_time as \"startTime\",end_time as \"endTime\" from oa_sync_batch where 1=1",
            "<if test='dateFrom != null'> and start_time::date &gt;= #{dateFrom} </if>",
            "<if test='dateTo != null'> and start_time::date &lt;= #{dateTo} </if>",
            "order by id desc limit #{limit}",
            "</script>"})
    List<OaSyncBatch> selectBatches(@Param("dateFrom") LocalDate dateFrom,
            @Param("dateTo") LocalDate dateTo, @Param("limit") int limit);

    @Select("select id,trigger_type as \"triggerType\",status,dry_run as \"dryRun\","
            + "date_from as \"dateFrom\",date_to as \"dateTo\",total_candidates as \"totalCandidates\","
            + "inserted_count as \"insertedCount\",skipped_count as \"skippedCount\",failed_count as \"failedCount\","
            + "message,start_time as \"startTime\",end_time as \"endTime\" "
            + "from oa_sync_batch where status='RUNNING' order by id desc limit 1")
    OaSyncBatch selectRunningBatch();

    @Select("select id,batch_id as \"batchId\",oa_data_id as \"oaDataId\",project_code as \"projectCode\","
            + "project_name as \"projectName\",status,message,create_time as \"createTime\" "
            + "from oa_sync_item where batch_id=#{batchId} order by id desc limit #{limit}")
    List<OaSyncItem> selectItems(@Param("batchId") Long batchId, @Param("limit") int limit);

    @Insert("insert into oa_sync_item(batch_id,oa_data_id,project_code,project_name,status,message,create_time) "
            + "values(#{batchId},#{oaDataId},#{projectCode},#{projectName},#{status},#{message},now())")
    int insertItem(OaSyncItem item);

    @Select({"<script>",
            "select project_code from proj_project where del_flag='0' and project_code in",
            "<foreach collection='codes' item='code' open='(' separator=',' close=')'>#{code}</foreach>",
            "</script>"})
    List<String> selectExistingCodes(@Param("codes") Collection<String> codes);
}
