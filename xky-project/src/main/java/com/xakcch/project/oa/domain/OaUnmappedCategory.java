package com.xakcch.project.oa.domain;

/** 已同步但尚未配置类别映射的 OA 类别统计。 */
public class OaUnmappedCategory
{
    private String oaCategoryName;
    private int projectCount;

    public String getOaCategoryName()
    {
        return oaCategoryName;
    }

    public void setOaCategoryName(String oaCategoryName)
    {
        this.oaCategoryName = oaCategoryName;
    }

    public int getProjectCount()
    {
        return projectCount;
    }

    public void setProjectCount(int projectCount)
    {
        this.projectCount = projectCount;
    }
}
