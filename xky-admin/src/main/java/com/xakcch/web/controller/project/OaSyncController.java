package com.xakcch.web.controller.project;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.xakcch.common.core.controller.BaseController;
import com.xakcch.common.core.domain.AjaxResult;
import com.xakcch.project.oa.domain.OaSyncBatch;
import com.xakcch.project.oa.domain.OaSyncItem;
import com.xakcch.project.oa.service.IOaSyncService;

/** OA 项目同步管理接口。 */
@RestController
@RequestMapping("/project/oa-sync")
public class OaSyncController extends BaseController
{
    private final IOaSyncService syncService;

    public OaSyncController(IOaSyncService syncService)
    {
        this.syncService = syncService;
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
    public AjaxResult trigger()
    {
        try
        {
            return AjaxResult.success(syncService.runSync("manual"));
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
}
