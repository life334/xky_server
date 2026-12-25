package com.xakcch.web.controller.project;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.xakcch.common.core.controller.BaseController;
import com.xakcch.common.core.domain.AjaxResult;
import com.xakcch.project.oa.domain.OaCategoryMapping;
import com.xakcch.project.oa.domain.OaSyncBatch;
import com.xakcch.project.oa.domain.OaSyncItem;
import com.xakcch.project.oa.service.IOaCategoryMappingService;
import com.xakcch.project.oa.service.IOaSyncService;

/** OA 项目同步管理接口。 */
@RestController
@RequestMapping("/project/oa-sync")
public class OaSyncController extends BaseController
{
    private final IOaSyncService syncService;
    private final IOaCategoryMappingService categoryMappingService;

    public OaSyncController(IOaSyncService syncService, IOaCategoryMappingService categoryMappingService)
    {
        this.syncService = syncService;
        this.categoryMappingService = categoryMappingService;
    }

    @PreAuthorize("@ss.hasPermi('project:project:oaSync')")
    @GetMapping("/status")
    public AjaxResult status()
    {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("enabled", syncService.isEnabled());
        data.put("running", syncService.getRunningBatch());
        data.put("latest", syncService.getLatestBatch());
        return AjaxResult.success(data);
    }

    @PreAuthorize("@ss.hasPermi('project:project:oaSync')")
    @GetMapping("/batches")
    public AjaxResult batches(@RequestParam(required = false) String dateFrom,
            @RequestParam(required = false) String dateTo,
            @RequestParam(defaultValue = "50") int limit)
    {
        try
        {
            return AjaxResult.success(syncService.listBatches(parseDate(dateFrom), parseDate(dateTo), limit));
        }
        catch (Exception ex)
        {
            return AjaxResult.error(ex.getMessage());
        }
    }

    @PreAuthorize("@ss.hasPermi('project:project:oaSync')")
    @PostMapping("/test")
    public AjaxResult testConnection()
    {
        try
        {
            return AjaxResult.success(syncService.testConnection());
        }
        catch (Exception ex)
        {
            return AjaxResult.error(ex.getMessage());
        }
    }

    @PreAuthorize("@ss.hasPermi('project:project:oaSync')")
    @PostMapping("/trigger")
    public AjaxResult trigger(@RequestParam(required = false) String dateFrom,
            @RequestParam(required = false) String dateTo)
    {
        try
        {
            return AjaxResult.success(syncService.runSync("manual", parseDate(dateFrom), parseDate(dateTo)));
        }
        catch (Exception ex)
        {
            return AjaxResult.error(ex.getMessage());
        }
    }

    @PreAuthorize("@ss.hasPermi('project:project:oaSync')")
    @GetMapping("/items")
    public AjaxResult items(@RequestParam(required = false) Long batchId,
            @RequestParam(defaultValue = "100") int limit)
    {
        Long id = batchId;
        if (id == null)
        {
            OaSyncBatch latest = syncService.getLatestBatch();
            id = latest == null ? null : latest.getId();
        }
        List<OaSyncItem> list = syncService.listItems(id, limit);
        return AjaxResult.success(list);
    }

    @PreAuthorize("@ss.hasPermi('project:project:oaSync')")
    @GetMapping("/category-mappings")
    public AjaxResult categoryMappings()
    {
        return AjaxResult.success(categoryMappingService.overview());
    }

    @PreAuthorize("@ss.hasPermi('project:project:oaSync')")
    @PostMapping("/category-mappings")
    public AjaxResult saveCategoryMapping(@RequestBody OaCategoryMapping mapping)
    {
        try
        {
            return AjaxResult.success(categoryMappingService.save(mapping));
        }
        catch (Exception ex)
        {
            return AjaxResult.error(ex.getMessage());
        }
    }

    @PreAuthorize("@ss.hasPermi('project:project:oaSync')")
    @DeleteMapping("/category-mappings/{id}")
    public AjaxResult deleteCategoryMapping(@PathVariable Long id)
    {
        return AjaxResult.success(categoryMappingService.delete(id));
    }

    @PreAuthorize("@ss.hasPermi('project:project:oaSync')")
    @PostMapping("/backfill-categories")
    public AjaxResult backfillCategories()
    {
        return AjaxResult.success(categoryMappingService.backfill());
    }

    private static LocalDate parseDate(String value)
    {
        if (value == null || value.trim().isEmpty())
        {
            return null;
        }
        try
        {
            return LocalDate.parse(value.trim());
        }
        catch (DateTimeParseException ex)
        {
            throw new IllegalArgumentException("日期格式应为 YYYY-MM-DD：" + value);
        }
    }
}
