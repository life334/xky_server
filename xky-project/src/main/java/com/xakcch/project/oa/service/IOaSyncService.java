package com.xakcch.project.oa.service;

import java.util.List;
import java.util.Map;
import com.xakcch.project.oa.domain.OaSyncBatch;
import com.xakcch.project.oa.domain.OaSyncItem;

public interface IOaSyncService
{
    OaSyncBatch runSync(String triggerType);

    Map<String, Object> testConnection();

    OaSyncBatch getLatestBatch();

    OaSyncBatch getRunningBatch();

    List<OaSyncItem> listItems(Long batchId, int limit);

    boolean isEnabled();
}
