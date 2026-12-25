package com.xakcch.project.oa.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import com.xakcch.project.oa.domain.OaSyncBatch;
import com.xakcch.project.oa.domain.OaSyncItem;

public interface IOaSyncService
{
    OaSyncBatch runSync(String triggerType);

    OaSyncBatch runSync(String triggerType, LocalDate dateFrom, LocalDate dateTo);

    Map<String, Object> testConnection();

    OaSyncBatch getLatestBatch();

    OaSyncBatch getRunningBatch();

    List<OaSyncBatch> listBatches(LocalDate dateFrom, LocalDate dateTo, int limit);

    List<OaSyncItem> listItems(Long batchId, int limit);

    boolean isEnabled();
}
