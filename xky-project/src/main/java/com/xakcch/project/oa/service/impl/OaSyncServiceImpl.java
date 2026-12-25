package com.xakcch.project.oa.service.impl;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import com.fasterxml.jackson.databind.JsonNode;
import com.xakcch.common.exception.ServiceException;
import com.xakcch.project.domain.ProjProject;
import com.xakcch.project.mapper.ProjProjectMapper;
import com.xakcch.project.oa.OaApiClient;
import com.xakcch.project.oa.OaException;
import com.xakcch.project.oa.OaFieldMapper;
import com.xakcch.project.oa.OaSyncProperties;
import com.xakcch.project.oa.domain.OaCategoryMapping;
import com.xakcch.project.oa.domain.OaSyncBatch;
import com.xakcch.project.oa.domain.OaSyncItem;
import com.xakcch.project.oa.mapper.OaCategoryMappingMapper;
import com.xakcch.project.oa.mapper.OaSyncMapper;
import com.xakcch.project.oa.service.IOaSyncService;
import com.xakcch.project.service.IProjProjectService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

/** OA 两阶段项目同步服务。 */
@Service
public class OaSyncServiceImpl implements IOaSyncService
{
    private static final Logger log = LoggerFactory.getLogger(OaSyncServiceImpl.class);

    private final OaSyncProperties properties;
    private final OaApiClient apiClient;
    private final OaFieldMapper fieldMapper;
    private final OaSyncMapper syncMapper;
    private final OaCategoryMappingMapper categoryMappingMapper;
    private final ProjProjectMapper projectMapper;
    private final IProjProjectService projectService;
    private final RedisTemplate<Object, Object> redisTemplate;

    public OaSyncServiceImpl(OaSyncProperties properties, OaApiClient apiClient, OaFieldMapper fieldMapper,
            OaSyncMapper syncMapper, OaCategoryMappingMapper categoryMappingMapper,
            ProjProjectMapper projectMapper, IProjProjectService projectService,
            RedisTemplate<Object, Object> redisTemplate)
    {
        this.properties = properties;
        this.apiClient = apiClient;
        this.fieldMapper = fieldMapper;
        this.syncMapper = syncMapper;
        this.categoryMappingMapper = categoryMappingMapper;
        this.projectMapper = projectMapper;
        this.projectService = projectService;
        this.redisTemplate = redisTemplate;
    }

    @Override
    public OaSyncBatch runSync(String triggerType)
    {
        return runSync(triggerType, null, null);
    }

    @Override
    public OaSyncBatch runSync(String triggerType, LocalDate dateFrom, LocalDate dateTo)
    {
        if (!properties.isEnabled())
        {
            throw new ServiceException("OA 同步未启用，请先在 application-oa.yml 中设置 oa.enabled=true");
        }
        validateConfig();
        LocalDate today = LocalDate.now();
        LocalDate from = dateFrom != null ? dateFrom
                : today.minusDays(Math.max(0, properties.getSync().getOverlapDays()));
        LocalDate to = dateTo != null ? dateTo : today;
        if (from.isAfter(to))
        {
            throw new ServiceException("OA 同步日期范围无效：开始日期不能晚于结束日期");
        }
        String lockToken = UUID.randomUUID().toString();
        if (!Boolean.TRUE.equals(redisTemplate.opsForValue().setIfAbsent(properties.getSync().getLockKey(),
                lockToken, properties.getSync().getLockTtlSeconds(), TimeUnit.SECONDS)))
        {
            throw new ServiceException("已有 OA 同步任务正在运行，请稍后再试");
        }
        ExecutorService executor = null;
        OaSyncBatch batch = new OaSyncBatch();
        try
        {
            OaSyncBatch running = syncMapper.selectRunningBatch();
            if (running != null)
            {
                syncMapper.markBatchFailed(running.getId(), "上次任务异常中断，已由新任务接管");
            }
            Set<String> unmappedCategories = ConcurrentHashMap.newKeySet();
            batch.setTriggerType(triggerType == null ? "manual" : triggerType);
            batch.setStatus("RUNNING");
            batch.setDryRun(properties.getSync().isDryRun());
            batch.setDateFrom(from);
            batch.setDateTo(to);
            batch.setStartTime(LocalDateTime.now());
            syncMapper.insertBatch(batch);

            List<Candidate> candidates = loadCandidates(from, to);
            batch.setTotalCandidates(candidates.size());
            Set<String> existing = loadExistingCodes(candidates);
            List<Candidate> pending = new ArrayList<>();
            int skipped = 0;
            int limit = Math.max(1, properties.getSync().getMaxProjectsPerRun());
            for (Candidate candidate : candidates)
            {
                if (existing.contains(candidate.projectCode))
                {
                    skipped++;
                    recordItem(batch.getId(), candidate, "SKIPPED", "项目编号已存在");
                }
                else if (pending.size() < limit)
                {
                    pending.add(candidate);
                }
                else
                {
                    skipped++;
                    recordItem(batch.getId(), candidate, "SKIPPED", "超过单批最大处理数量");
                }
            }
            batch.setSkippedCount(skipped);

            int concurrency = Math.max(1, properties.getSync().getDetailConcurrency());
            executor = Executors.newFixedThreadPool(concurrency);
            List<Callable<ItemResult>> tasks = new ArrayList<>();
            for (Candidate candidate : pending)
            {
                tasks.add(() -> processCandidate(candidate));
            }
            int inserted = 0;
            int failed = 0;
            if (!tasks.isEmpty())
            {
                for (Future<ItemResult> future : executor.invokeAll(tasks))
                {
                    ItemResult result = future.get();
                    recordItem(batch.getId(), result.candidate, result.status, result.message);
                    if (result.unmappedCategory != null)
                    {
                        unmappedCategories.add(result.unmappedCategory);
                    }
                    if ("INSERTED".equals(result.status) || "DRY_RUN".equals(result.status)
                            || "INSERTED_UNMAPPED".equals(result.status))
                    {
                        inserted++;
                    }
                    else if ("FAILED".equals(result.status))
                    {
                        failed++;
                    }
                    else
                    {
                        skipped++;
                    }
                    batch.setInsertedCount(inserted);
                    batch.setSkippedCount(skipped);
                    batch.setFailedCount(failed);
                    batch.setMessage("正在同步，已处理 " + (inserted + skipped + failed) + " 条");
                    syncMapper.updateBatchProgress(batch);
                }
            }
            batch.setInsertedCount(inserted);
            batch.setSkippedCount(skipped);
            batch.setFailedCount(failed);
            batch.setEndTime(LocalDateTime.now());
            if (failed > 0 && inserted + skipped > 0)
            {
                batch.setStatus("PARTIAL");
            }
            else if (failed > 0)
            {
                batch.setStatus("FAILED");
            }
            else
            {
                batch.setStatus("SUCCESS");
            }
            String message = buildResultMessage(batch);
            if (!unmappedCategories.isEmpty())
            {
                List<String> names = new ArrayList<>(unmappedCategories);
                Collections.sort(names);
                message += "；OA 类别未映射（已入库待回填）：" + String.join("、", names);
            }
            batch.setMessage(message);
            syncMapper.updateBatchResult(batch);
            log.info("[oaSync] 批次完成 id={}, status={}, candidates={}, inserted={}, skipped={}, failed={}, dryRun={}",
                    batch.getId(), batch.getStatus(), batch.getTotalCandidates(), inserted, skipped, failed,
                    batch.isDryRun());
            return batch;
        }
        catch (ServiceException ex)
        {
            failBatch(batch, ex.getMessage());
            throw ex;
        }
        catch (Exception ex)
        {
            String message = "OA 同步失败：" + safeMessage(ex);
            failBatch(batch, message);
            throw new OaException(message, ex);
        }
        finally
        {
            if (executor != null)
            {
                executor.shutdownNow();
            }
            releaseLock(properties.getSync().getLockKey(), lockToken);
        }
    }

    @Override
    public Map<String, Object> testConnection()
    {
        validateConfig();
        apiClient.authenticate();
        JsonNode root = apiClient.listPage(1, 1);
        JsonNode groups = readNode(root, properties.getList().getDataPath());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ok", true);
        result.put("message", "OA 登录与列表接口连接成功");
        List<RowWithDate> rows = extractRows(groups, readNode(root, "data.displayData"),
                properties.getList().getDateGroupField());
        result.put("rowCount", rows.size());
        if (!rows.isEmpty())
        {
            result.put("firstRowDate", rows.get(0).dateText);
            List<String> fields = new ArrayList<>();
            rows.get(0).row.fieldNames().forEachRemaining(fields::add);
            result.put("sampleFields", fields);
        }
        if (properties.getDetail().isEnabled())
        {
            if (rows.isEmpty())
            {
                result.put("detailOk", false);
                result.put("detailMessage", "列表为空，未验证详情接口");
            }
            else
            {
                String dataId = text(rows.get(0).row, properties.getList().getDataIdField());
                JsonNode detail = apiClient.detail(properties.getDetail().getFormId(), dataId);
                JsonNode dataDetails = readNode(detail,
                        properties.getDetail().getFormDataPath() + ".dataDetails");
                List<String> detailFieldIds = new ArrayList<>();
                if (dataDetails != null && dataDetails.isArray())
                {
                    for (JsonNode item : dataDetails)
                    {
                        String fieldId = text(item, "fieldId");
                        if (fieldId != null && !fieldId.isEmpty())
                        {
                            detailFieldIds.add(fieldId);
                        }
                    }
                }
                result.put("detailOk", true);
                result.put("detailFieldCount", detailFieldIds.size());
                result.put("detailFieldIds", detailFieldIds);
                result.put("message", "OA 登录、列表与详情接口连接成功");
            }
        }
        return result;
    }

    @Override
    public OaSyncBatch getLatestBatch()
    {
        return syncMapper.selectLatestBatch();
    }

    @Override
    public OaSyncBatch getRunningBatch()
    {
        return syncMapper.selectRunningBatch();
    }

    @Override
    public List<OaSyncBatch> listBatches(LocalDate dateFrom, LocalDate dateTo, int limit)
    {
        return syncMapper.selectBatches(dateFrom, dateTo, Math.min(Math.max(limit, 1), 200));
    }

    @Override
    public List<OaSyncItem> listItems(Long batchId, int limit)
    {
        if (batchId == null)
        {
            return Collections.emptyList();
        }
        return syncMapper.selectItems(batchId, Math.min(Math.max(limit, 1), 500));
    }

    @Override
    public boolean isEnabled()
    {
        return properties.isEnabled();
    }

    private List<Candidate> loadCandidates(LocalDate from, LocalDate to)
    {
        Set<LocalDate> targetDates = new HashSet<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1))
        {
            targetDates.add(date);
        }
        List<Candidate> candidates = new ArrayList<>();
        Set<String> seenCodes = new HashSet<>();
        Set<String> pageSignatures = new HashSet<>();
        int pageSize = Math.max(1, properties.getList().getPageSize());
        int maxPages = Math.max(1, properties.getList().getMaxPages());
        for (int page = 1; page <= maxPages; page++)
        {
            JsonNode root = apiClient.listPage(page, pageSize);
            JsonNode groups = readNode(root, properties.getList().getDataPath());
            if (groups == null || !groups.isArray())
            {
                throw new OaException("OA 列表响应结构异常，期望 " + properties.getList().getDataPath() + " 为数组");
            }
            if (groups.size() == 0)
            {
                break;
            }
            JsonNode displayData = readNode(root, "data.displayData");
            JsonNode columns = readNode(root, "data.columns");
            List<RowWithDate> rows = extractRows(groups, displayData, properties.getList().getDateGroupField());
            if (rows.isEmpty())
            {
                break;
            }
            String signature = pageSignature(rows);
            if (!pageSignatures.add(signature))
            {
                throw new OaException("OA 列表分页出现重复页，已停止同步，页码=" + page);
            }
            boolean olderFound = false;
            for (RowWithDate entry : rows)
            {
                if (entry.date == null)
                {
                    continue;
                }
                if (entry.date.isBefore(from))
                {
                    olderFound = true;
                    continue;
                }
                if (!targetDates.contains(entry.date))
                {
                    continue;
                }
                String code = text(entry.row, properties.getList().getProjectCodeField());
                if (code == null || code.isEmpty())
                {
                    continue;
                }
                if (seenCodes.add(code))
                {
                    candidates.add(new Candidate(entry.row, entry.displayRow, columns, code,
                            text(entry.row, "xmmc"), text(entry.row, properties.getList().getDataIdField())));
                }
            }
            if (olderFound || !hasMore(root))
            {
                break;
            }
        }
        return candidates;
    }

    /** 兼容 OA 列表的平铺项目数组与按日期分组数组两种结构，并按索引配对 displayData 中文显示值。 */
    private static List<RowWithDate> extractRows(JsonNode array, JsonNode displayData, String dateField)
    {
        List<RowWithDate> rows = new ArrayList<>();
        if (array == null || !array.isArray())
        {
            return rows;
        }
        int index = 0;
        for (JsonNode item : array)
        {
            if (item == null || !item.isObject())
            {
                continue;
            }
            JsonNode nested = item.get("data");
            if (nested != null && nested.isArray())
            {
                String dateText = OaApiClient.readPath(item, dateField);
                LocalDate date = parseGroupDate(dateText);
                for (JsonNode row : nested)
                {
                    if (row != null && row.isObject())
                    {
                        JsonNode display = displayData != null && displayData.isArray()
                                && index < displayData.size() ? displayData.get(index) : null;
                        rows.add(new RowWithDate(row, display, dateText, date));
                        index++;
                    }
                }
            }
            else
            {
                String dateText = OaApiClient.readPath(item, dateField);
                JsonNode display = displayData != null && displayData.isArray()
                        && index < displayData.size() ? displayData.get(index) : null;
                rows.add(new RowWithDate(item, display, dateText, parseGroupDate(dateText)));
                index++;
            }
        }
        return rows;
    }

    private static boolean hasMore(JsonNode root)
    {
        JsonNode node = readNode(root, "data.hasMore");
        return node == null || !node.isBoolean() || node.asBoolean();
    }

    private Set<String> loadExistingCodes(List<Candidate> candidates)
    {
        Set<String> existing = new HashSet<>();
        if (candidates.isEmpty())
        {
            return existing;
        }
        List<String> codes = new ArrayList<>();
        for (Candidate candidate : candidates)
        {
            codes.add(candidate.projectCode);
        }
        for (int i = 0; i < codes.size(); i += 500)
        {
            List<String> chunk = codes.subList(i, Math.min(codes.size(), i + 500));
            existing.addAll(syncMapper.selectExistingCodes(chunk));
        }
        return existing;
    }

    private ItemResult processCandidate(Candidate candidate)
    {
        try
        {
            String formId = properties.getDetail().getFormId();
            JsonNode detail = null;
            if (properties.getDetail().isEnabled())
            {
                if (formId == null || formId.isEmpty())
                {
                    throw new OaException("oa.detail.form-id 未配置");
                }
                detail = apiClient.detail(formId, candidate.dataId);
            }
            ProjProject project = fieldMapper.map(candidate.row, candidate.displayRow, candidate.columns,
                    detail, formId, candidate.dataId);
            if (!candidate.projectCode.equals(project.getProjectCode()))
            {
                throw new OaException("列表项目编号与详情项目编号不一致：" + candidate.projectCode);
            }
            String oaCategory = project.getEngineeringProject() == null ? null
                    : project.getEngineeringProject().trim();
            OaCategoryMapping mapping = resolveCategoryMapping(oaCategory);
            if (mapping != null && mapping.getCategoryName() != null && !mapping.getCategoryName().trim().isEmpty())
            {
                // 命中映射：外键与文本列同时写系统类别口径，保证列表、修改弹窗、导出一致；
                // OA 原始类别名已留痕 extraData.oaOriginalCategory，可溯源、可重映射。
                String canonicalName = mapping.getCategoryName().trim();
                project.setProjectCategoryId(mapping.getCategoryId());
                project.setEngineeringProject(canonicalName);
                project.setCategoryName(canonicalName);
            }
            String unmapped = mapping == null && oaCategory != null && !oaCategory.isEmpty() ? oaCategory : null;
            if (properties.getSync().isDryRun())
            {
                String message = unmapped == null ? "试运行，未写入数据库"
                        : "试运行，未写入数据库；OA 类别「" + unmapped + "」未配置映射，请维护映射后回填";
                return ItemResult.of(candidate, "DRY_RUN", message, unmapped);
            }
            ProjProject query = new ProjProject();
            query.setProjectCode(candidate.projectCode);
            if (projectMapper.checkProjectCodeUnique(query) != null)
            {
                return ItemResult.of(candidate, "SKIPPED", "项目编号已存在", null);
            }
            int rows = projectService.insertProject(project);
            if (rows > 0)
            {
                if (unmapped == null)
                {
                    return ItemResult.of(candidate, "INSERTED", "同步成功", null);
                }
                return ItemResult.of(candidate, "INSERTED_UNMAPPED",
                        "同步成功；OA 类别「" + unmapped + "」未配置映射，project_category_id 为空，请维护映射后回填",
                        unmapped);
            }
            return ItemResult.of(candidate, "FAILED", "项目新增影响行数为 0", null);
        }
        catch (DuplicateKeyException ex)
        {
            return ItemResult.of(candidate, "SKIPPED", "项目编号已存在（并发唯一约束）", null);
        }
        catch (Exception ex)
        {
            return ItemResult.of(candidate, "FAILED", safeMessage(ex), null);
        }
    }

    private OaCategoryMapping resolveCategoryMapping(String oaCategoryName)
    {
        if (oaCategoryName == null || oaCategoryName.isEmpty())
        {
            return null;
        }
        OaCategoryMapping mapping = categoryMappingMapper.selectByOaName(oaCategoryName);
        if (mapping == null || mapping.getCategoryId() == null)
        {
            return null;
        }
        if (categoryMappingMapper.selectValidCategoryId(mapping.getCategoryId()) == null)
        {
            return null;
        }
        if (mapping.getCategoryName() == null || mapping.getCategoryName().trim().isEmpty())
        {
            return null;
        }
        return mapping;
    }

    private void recordItem(Long batchId, Candidate candidate, String status, String message)
    {
        OaSyncItem item = new OaSyncItem();
        item.setBatchId(batchId);
        item.setOaDataId(candidate.dataId);
        item.setProjectCode(candidate.projectCode);
        item.setProjectName(candidate.projectName);
        item.setStatus(status);
        item.setMessage(truncate(message, 1000));
        syncMapper.insertItem(item);
    }

    private void failBatch(OaSyncBatch batch, String message)
    {
        if (batch.getId() == null)
        {
            return;
        }
        syncMapper.markBatchFailed(batch.getId(), truncate(message, 2000));
    }

    private void validateConfig()
    {
        if (properties.getBaseUrl() == null || properties.getBaseUrl().trim().isEmpty())
        {
            throw new ServiceException("OA 配置缺失：oa.base-url");
        }
        if (properties.getLogin().getUsername() == null || properties.getLogin().getUsername().isEmpty()
                || properties.getLogin().getPassword() == null || properties.getLogin().getPassword().isEmpty())
        {
            throw new ServiceException("OA 配置缺失：oa.login.username / oa.login.password");
        }
        if (properties.getList().getPath() == null || properties.getList().getPath().isEmpty())
        {
            throw new ServiceException("OA 配置缺失：oa.list.path");
        }
        if (properties.getDetail().isEnabled()
                && (properties.getDetail().getPath() == null || properties.getDetail().getPath().isEmpty()
                        || properties.getDetail().getFormId() == null || properties.getDetail().getFormId().isEmpty()))
        {
            throw new ServiceException("OA 配置缺失：oa.detail.path / oa.detail.form-id");
        }
    }

    private static LocalDate parseGroupDate(String value)
    {
        if (value == null || value.isEmpty())
        {
            return null;
        }
        try
        {
            return LocalDate.parse(value.substring(0, Math.min(10, value.length())));
        }
        catch (RuntimeException ex)
        {
            return null;
        }
    }

    private String pageSignature(List<RowWithDate> rows)
    {
        RowWithDate first = rows.get(0);
        RowWithDate last = rows.get(rows.size() - 1);
        String firstCode = text(first.row, properties.getList().getProjectCodeField());
        String lastCode = text(last.row, properties.getList().getProjectCodeField());
        return rows.size() + "|" + first.dateText + "|" + last.dateText + "|" + firstCode + "|" + lastCode;
    }

    private String buildResultMessage(OaSyncBatch batch)
    {
        String action = batch.isDryRun() ? "试运行完成" : "同步完成";
        return action + "：候选 " + batch.getTotalCandidates() + "，新增/待新增 " + batch.getInsertedCount()
                + "，跳过 " + batch.getSkippedCount() + "，失败 " + batch.getFailedCount();
    }

    private void releaseLock(String key, String token)
    {
        try
        {
            DefaultRedisScript<Long> script = new DefaultRedisScript<>();
            script.setScriptText("if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end");
            script.setResultType(Long.class);
            redisTemplate.execute(script, Collections.singletonList(key), token);
        }
        catch (Exception ex)
        {
            log.warn("[oaSync] 释放运行锁失败，将等待 TTL 自动过期：{}", safeMessage(ex));
        }
    }

    private static JsonNode readNode(JsonNode root, String path)
    {
        if (root == null || path == null || path.isEmpty())
        {
            return null;
        }
        JsonNode current = root;
        for (String part : path.split("\\."))
        {
            if (current == null)
            {
                return null;
            }
            current = current.get(part);
        }
        return current;
    }

    private static String text(JsonNode node, String field)
    {
        if (node == null || field == null)
        {
            return null;
        }
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText().trim();
    }

    private static String safeMessage(Exception ex)
    {
        if (ex == null)
        {
            return "未知错误";
        }
        String message = ex.getMessage();
        return truncate(message == null ? ex.getClass().getSimpleName() : message, 1000);
    }

    private static String truncate(String value, int max)
    {
        if (value == null)
        {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static final class RowWithDate
    {
        private final JsonNode row;
        private final JsonNode displayRow;
        private final String dateText;
        private final LocalDate date;

        private RowWithDate(JsonNode row, JsonNode displayRow, String dateText, LocalDate date)
        {
            this.row = row;
            this.displayRow = displayRow;
            this.dateText = dateText;
            this.date = date;
        }
    }

    private static final class Candidate
    {
        private final JsonNode row;
        private final JsonNode displayRow;
        private final JsonNode columns;
        private final String projectCode;
        private final String projectName;
        private final String dataId;

        private Candidate(JsonNode row, JsonNode displayRow, JsonNode columns, String projectCode,
                String projectName, String dataId)
        {
            this.row = row;
            this.displayRow = displayRow;
            this.columns = columns;
            this.projectCode = projectCode;
            this.projectName = projectName;
            this.dataId = dataId;
        }
    }

    private static final class ItemResult
    {
        private final Candidate candidate;
        private final String status;
        private final String message;
        private final String unmappedCategory;

        private ItemResult(Candidate candidate, String status, String message, String unmappedCategory)
        {
            this.candidate = candidate;
            this.status = status;
            this.message = message;
            this.unmappedCategory = unmappedCategory;
        }

        private static ItemResult of(Candidate candidate, String status, String message, String unmappedCategory)
        {
            return new ItemResult(candidate, status, message, unmappedCategory);
        }
    }
}
