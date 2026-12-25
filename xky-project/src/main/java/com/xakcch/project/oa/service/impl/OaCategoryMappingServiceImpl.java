package com.xakcch.project.oa.service.impl;

import java.util.LinkedHashMap;
import java.util.Map;
import com.xakcch.common.exception.ServiceException;
import com.xakcch.common.utils.SecurityUtils;
import com.xakcch.project.oa.domain.OaCategoryMapping;
import com.xakcch.project.oa.mapper.OaCategoryMappingMapper;
import com.xakcch.project.oa.service.IOaCategoryMappingService;
import org.springframework.stereotype.Service;

/** OA 类别映射维护与存量回填。 */
@Service
public class OaCategoryMappingServiceImpl implements IOaCategoryMappingService
{
    private final OaCategoryMappingMapper mapper;

    public OaCategoryMappingServiceImpl(OaCategoryMappingMapper mapper)
    {
        this.mapper = mapper;
    }

    @Override
    public Map<String, Object> overview()
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("mappings", mapper.selectList());
        result.put("unmapped", mapper.selectUnmappedCategories());
        result.put("pendingBackfillCount", mapper.countPendingBackfill());
        return result;
    }

    @Override
    public OaCategoryMapping save(OaCategoryMapping mapping)
    {
        if (mapping == null || mapping.getOaCategoryName() == null || mapping.getOaCategoryName().trim().isEmpty())
        {
            throw new ServiceException("OA 类别名称不能为空");
        }
        if (mapping.getCategoryId() == null || mapper.selectValidCategoryId(mapping.getCategoryId()) == null)
        {
            throw new ServiceException("请选择有效的系统项目类别");
        }
        mapping.setOaCategoryName(mapping.getOaCategoryName().trim());
        String user = currentUser();
        OaCategoryMapping exists = mapper.selectByOaName(mapping.getOaCategoryName());
        if (mapping.getId() != null && exists != null && !mapping.getId().equals(exists.getId()))
        {
            throw new ServiceException("OA 类别「" + mapping.getOaCategoryName() + "」已配置映射");
        }
        if (exists != null)
        {
            mapping.setId(exists.getId());
            mapping.setUpdateBy(user);
            mapper.updateMapping(mapping);
        }
        else
        {
            mapping.setId(null);
            mapping.setCreateBy(user);
            mapper.insertMapping(mapping);
        }
        return mapper.selectByOaName(mapping.getOaCategoryName());
    }

    @Override
    public int delete(Long id)
    {
        if (id == null)
        {
            return 0;
        }
        return mapper.deleteMapping(id);
    }

    @Override
    public int backfill()
    {
        return mapper.backfillByMapping();
    }

    private static String currentUser()
    {
        try
        {
            String user = SecurityUtils.getUsername();
            return user == null || user.isEmpty() ? "oa-sync" : user;
        }
        catch (Exception ex)
        {
            return "oa-sync";
        }
    }
}
