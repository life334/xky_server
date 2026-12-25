package com.xakcch.project.oa.service;

import java.util.Map;
import com.xakcch.project.oa.domain.OaCategoryMapping;

/** OA 类别映射维护与存量回填。 */
public interface IOaCategoryMappingService
{
    Map<String, Object> overview();

    OaCategoryMapping save(OaCategoryMapping mapping);

    int delete(Long id);

    int backfill();
}
