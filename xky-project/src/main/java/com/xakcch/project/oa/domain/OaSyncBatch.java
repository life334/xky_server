package com.xakcch.project.oa.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** OA 同步批次。 */
public class OaSyncBatch
{
    private Long id;
    private String triggerType;
    private String status;
    private boolean dryRun;
    private LocalDate dateFrom;
    private LocalDate dateTo;
    private int totalCandidates;
    private int insertedCount;
    private int skippedCount;
    private int failedCount;
    private String message;
    private LocalDateTime startTime;
    private LocalDateTime endTime;

    public Long getId()
    {
        return id;
    }

    public void setId(Long id)
    {
        this.id = id;
    }

    public String getTriggerType()
    {
        return triggerType;
    }

    public void setTriggerType(String triggerType)
    {
        this.triggerType = triggerType;
    }

    public String getStatus()
    {
        return status;
    }

    public void setStatus(String status)
    {
        this.status = status;
    }

    public boolean isDryRun()
    {
        return dryRun;
    }

    public void setDryRun(boolean dryRun)
    {
        this.dryRun = dryRun;
    }

    public LocalDate getDateFrom()
    {
        return dateFrom;
    }

    public void setDateFrom(LocalDate dateFrom)
    {
        this.dateFrom = dateFrom;
    }

    public LocalDate getDateTo()
    {
        return dateTo;
    }

    public void setDateTo(LocalDate dateTo)
    {
        this.dateTo = dateTo;
    }

    public int getTotalCandidates()
    {
        return totalCandidates;
    }

    public void setTotalCandidates(int totalCandidates)
    {
        this.totalCandidates = totalCandidates;
    }

    public int getInsertedCount()
    {
        return insertedCount;
    }

    public void setInsertedCount(int insertedCount)
    {
        this.insertedCount = insertedCount;
    }

    public int getSkippedCount()
    {
        return skippedCount;
    }

    public void setSkippedCount(int skippedCount)
    {
        this.skippedCount = skippedCount;
    }

    public int getFailedCount()
    {
        return failedCount;
    }

    public void setFailedCount(int failedCount)
    {
        this.failedCount = failedCount;
    }

    public String getMessage()
    {
        return message;
    }

    public void setMessage(String message)
    {
        this.message = message;
    }

    public LocalDateTime getStartTime()
    {
        return startTime;
    }

    public void setStartTime(LocalDateTime startTime)
    {
        this.startTime = startTime;
    }

    public LocalDateTime getEndTime()
    {
        return endTime;
    }

    public void setEndTime(LocalDateTime endTime)
    {
        this.endTime = endTime;
    }
}
