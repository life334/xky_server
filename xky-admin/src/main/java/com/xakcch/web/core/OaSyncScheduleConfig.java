package com.xakcch.web.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;
import com.xakcch.project.oa.service.IOaSyncService;

/** OA 项目同步定时调度，默认每天 12:00、23:00。 */
@Configuration
public class OaSyncScheduleConfig
{
    private static final Logger log = LoggerFactory.getLogger(OaSyncScheduleConfig.class);

    @Autowired
    private IOaSyncService syncService;

    @Scheduled(cron = "${oa.sync.cron:0 0 12,23 * * ?}")
    public void syncProjects()
    {
        if (!syncService.isEnabled())
        {
            return;
        }
        try
        {
            syncService.runSync("schedule");
        }
        catch (Exception ex)
        {
            log.error("[oaSync] 定时同步失败：{}", ex.getMessage());
        }
    }
}
