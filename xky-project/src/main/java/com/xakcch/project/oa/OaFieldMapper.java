package com.xakcch.project.oa;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.xakcch.project.domain.ProjProject;
import org.springframework.stereotype.Component;

/**
 * 将 OA 列表记录、displayData 中文显示值、列表 columns 标签字典与详情 dataDetails 映射为项目系统对象。
 *
 * <p>取值优先级：详情字段映射 > displayData 显示值 > 列表原始值。</p>
 * <p>详情字段值可能为 content、dataText.content 或 dataOptions[].content；
 * 中文标签来自列表 columns 的 title/fieldId 对应关系，也兼容 formLayout 结构。</p>
 */
@Component
public class OaFieldMapper
{
    /** 需要按中文标签结构化留痕到 extraData.oaNamedFields 的详情字段。 */
    private static final String[] OA_NAMED_KEYS = {
            "categoryName", "projectNature", "projectLocation", "categoryLevel2", "region" };

    private final OaSyncProperties properties;
    private final ObjectMapper objectMapper;

    public OaFieldMapper(OaSyncProperties properties, ObjectMapper objectMapper)
    {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public ProjProject map(JsonNode listRow, JsonNode displayRow, JsonNode columns,
            JsonNode detailRoot, String formId, String dataId)
    {
        if (listRow == null)
        {
            throw new OaException("OA 列表记录为空");
        }
        Map<String, String> byFieldId = new HashMap<>();
        Map<String, String> byLabel = new LinkedHashMap<>();
        ObjectNode detailFields = objectMapper.createObjectNode();
        if (detailRoot != null)
        {
            JsonNode formData = readNode(detailRoot, properties.getDetail().getFormDataPath());
            if (formData == null)
            {
                throw new OaException("OA 详情缺少 " + properties.getDetail().getFormDataPath());
            }
            if (formData.isArray())
            {
                // 兼容旧结构：formData 本身就是 [{"fieldId":"...","textValue":"..."}]
                for (JsonNode item : formData)
                {
                    String fieldId = firstText(item, "fieldId", "field_id", "id");
                    String value = extractDetailValue(item);
                    if (fieldId != null && value != null)
                    {
                        byFieldId.put(fieldId, value);
                        detailFields.put(fieldId, value);
                    }
                }
            }
            else if (formData.isObject())
            {
                // 真实结构：formData.dataDetails 数组，值可能在 content / dataText.content / dataOptions[].content
                JsonNode details = formData.get("dataDetails");
                if (details != null && details.isArray())
                {
                    for (JsonNode item : details)
                    {
                        String fieldId = firstText(item, "fieldId", "field_id", "id");
                        String value = extractDetailValue(item);
                        if (fieldId != null)
                        {
                            if (value != null)
                            {
                                byFieldId.put(fieldId, value);
                            }
                            if (detailFields.has(fieldId))
                            {
                                // 同一 fieldId 出现多次时保留非空值
                                continue;
                            }
                            detailFields.put(fieldId, value == null ? "" : value);
                        }
                    }
                }
            }
            collectLayoutLabels(readNode(detailRoot, properties.getDetail().getFormLayoutPath()), byFieldId, byLabel);
        }
        // 列表 columns 提供 fieldId -> 中文标题字典，与详情 dataDetails 的 fieldId 对应
        collectLayoutLabels(columns, byFieldId, byLabel);

        String codeField = properties.getList().getProjectCodeField();
        String dateField = properties.getList().getDateGroupField();

        ProjProject project = new ProjProject();
        project.setProjectCode(firstNonBlank(
                mapped("projectCode", byFieldId, byLabel),
                displayText(displayRow, codeField), text(listRow, codeField)));
        project.setProjectName(firstNonBlank(
                mapped("projectName", byFieldId, byLabel),
                displayText(displayRow, "xmmc"), text(listRow, "xmmc")));
        project.setClientUnit(firstNonBlank(
                mapped("clientUnit", byFieldId, byLabel),
                displayText(displayRow, "wtdw"), text(listRow, "wtdw")));
        project.setLeaderNames(firstNonBlank(
                mapped("leaderNames", byFieldId, byLabel),
                displayText(displayRow, "xmfzr"), text(listRow, "xmfzr")));
        String oaCategory = firstNonBlank(
                mapped("categoryName", byFieldId, byLabel),
                displayText(displayRow, "xmlx"), text(listRow, "xmlx"));
        project.setEngineeringProject(oaCategory);
        project.setContactName(firstNonBlank(
                mapped("contactName", byFieldId, byLabel),
                displayText(displayRow, "lxr"), text(listRow, "lxr")));
        project.setContactPhone(firstNonBlank(
                mapped("contactPhone", byFieldId, byLabel),
                displayText(displayRow, "lxdh"), text(listRow, "lxdh")));
        project.setProjectLocation(firstNonBlank(
                mapped("projectLocation", byFieldId, byLabel),
                displayText(displayRow, "gcdd"), text(listRow, "gcdd")));
        project.setAssignDate(parseDate(firstNonBlank(
                mapped("assignDate", byFieldId, byLabel),
                displayText(displayRow, dateField), text(listRow, dateField))));
        // OA 工程性质（市场性任务/指令性任务）与本地 projectNature 同义，归一化后写入项目性质。
        String nature = normalizeProjectNature(mapped("projectNature", byFieldId, byLabel));
        if (nature != null)
        {
            project.setProjectNature(nature);
        }
        project.setDataSource("oa");
        project.setCreateBy(properties.getOperator());

        ObjectNode extra = objectMapper.createObjectNode();
        extra.put("oaFormId", formId == null ? "" : formId);
        extra.put("oaDataId", dataId == null ? "" : dataId);
        // OA 原始类别名（项目类型三级）单独留痕：同步命中映射后 engineering_project 会改写成系统规范名，
        // 重映射 / 批量回填仍需靠这个原值反查 OA 类别映射。
        if (oaCategory != null && !oaCategory.isEmpty())
        {
            extra.put("oaOriginalCategory", oaCategory);
        }
        // 详情字段全量留痕（项目类型二级/三级、工程性质、所属区域等），便于核对中文标签并配置映射。
        if (detailFields.size() > 0)
        {
            extra.set("oaDetailFields", detailFields);
        }
        // 按配置的中文标签结构化留痕，避免因列表 columns 缺少标签而丢字段语义。
        ObjectNode namedFields = objectMapper.createObjectNode();
        for (String key : OA_NAMED_KEYS)
        {
            String value = mapped(key, byFieldId, byLabel);
            if (value != null && !value.isEmpty())
            {
                String label = properties.getLabelMapping().get(key);
                namedFields.put(label == null || label.isEmpty() ? key : label, value);
            }
        }
        if (namedFields.size() > 0)
        {
            extra.set("oaNamedFields", namedFields);
        }
        if (!byLabel.isEmpty())
        {
            ObjectNode named = objectMapper.createObjectNode();
            byLabel.forEach(named::put);
            extra.set("oaDetailLabels", named);
        }
        String updateTime = detailRoot == null ? null
                : OaApiClient.readPath(detailRoot, properties.getDetail().getUpdateTimePath());
        if (updateTime == null || updateTime.isEmpty())
        {
            updateTime = text(listRow, "update_time");
        }
        if (updateTime != null && !updateTime.isEmpty())
        {
            extra.put("oaUpdateTime", updateTime);
        }
        project.setExtraData(extra.toString());

        if (project.getProjectCode() == null || project.getProjectCode().isEmpty())
        {
            throw new OaException("OA 项目编号为空，不能同步");
        }
        return project;
    }

    /** 详情字段值提取：content / dataText.content / dataOptions[].content。 */
    private static String extractDetailValue(JsonNode item)
    {
        if (item == null || !item.isObject())
        {
            return null;
        }
        String direct = firstText(item, "content", "textValue", "value", "fieldValue");
        if (direct != null)
        {
            return direct;
        }
        JsonNode dataText = item.get("dataText");
        if (dataText != null)
        {
            String textValue = firstText(dataText, "content", "textValue", "value");
            if (textValue != null)
            {
                return textValue;
            }
        }
        JsonNode options = item.get("dataOptions");
        if (options != null && options.isArray())
        {
            List<String> contents = new ArrayList<>();
            for (JsonNode option : options)
            {
                String content = firstText(option, "content", "name", "text");
                if (content != null && !contents.contains(content))
                {
                    contents.add(content);
                }
            }
            if (!contents.isEmpty())
            {
                return String.join(",", contents);
            }
        }
        return null;
    }

    private String mapped(String key, Map<String, String> byFieldId, Map<String, String> byLabel)
    {
        String fieldId = properties.getFieldMapping().get(key);
        if (fieldId != null && byFieldId.containsKey(fieldId))
        {
            return byFieldId.get(fieldId);
        }
        String label = properties.getLabelMapping().get(key);
        if (label != null && byLabel.containsKey(label))
        {
            return byLabel.get(label);
        }
        return null;
    }

    /** OA 工程性质「市场性任务/指令性任务」→ 本地 projectNature（normal/mandate）；未知值返回 null 不写库。 */
    private static String normalizeProjectNature(String value)
    {
        if (value == null || value.trim().isEmpty())
        {
            return null;
        }
        String v = value.trim();
        if (v.contains("指令性"))
        {
            return "mandate";
        }
        if (v.contains("市场性"))
        {
            return "normal";
        }
        return null;
    }

    /** displayData 中关联字段常为 [{"name":"中文","id":"..."}] 形式的 JSON 字符串，提取 name。 */
    private String displayText(JsonNode displayRow, String key)
    {
        String value = text(displayRow, key);
        if (value == null || value.trim().isEmpty())
        {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.startsWith("["))
        {
            try
            {
                JsonNode array = objectMapper.readTree(trimmed);
                if (array.isArray())
                {
                    List<String> names = new ArrayList<>();
                    for (JsonNode item : array)
                    {
                        String name = firstText(item, "name", "textValue", "title");
                        if (name != null && !names.contains(name))
                        {
                            names.add(name);
                        }
                    }
                    if (!names.isEmpty())
                    {
                        return String.join(",", names);
                    }
                }
            }
            catch (Exception ignored)
            {
                // 非数组 JSON 时按原字符串返回
            }
        }
        return trimmed;
    }

    private void collectLayoutLabels(JsonNode node, Map<String, String> byFieldId, Map<String, String> out)
    {
        if (node == null)
        {
            return;
        }
        if (node.isArray())
        {
            for (JsonNode child : node)
            {
                collectLayoutLabels(child, byFieldId, out);
            }
            return;
        }
        if (!node.isObject())
        {
            return;
        }
        String fieldId = firstText(node, "fieldId", "field_id", "id");
        String label = firstText(node, "title", "label", "fieldName", "fieldLabel", "name");
        if (fieldId != null && label != null && byFieldId.containsKey(fieldId) && !out.containsKey(label))
        {
            out.put(label, byFieldId.get(fieldId));
        }
        Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
        while (fields.hasNext())
        {
            JsonNode child = fields.next().getValue();
            if (child.isContainerNode())
            {
                collectLayoutLabels(child, byFieldId, out);
            }
        }
    }

    private Date parseDate(String value)
    {
        if (value == null || value.trim().isEmpty())
        {
            return null;
        }
        String v = value.trim();
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern(properties.getList().getDateFormat());
        try
        {
            LocalDate date = LocalDate.parse(v.length() > 10 ? v.substring(0, 10) : v, formatter);
            return Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant());
        }
        catch (RuntimeException ex)
        {
            throw new OaException("OA 日期格式无法解析：" + v + "，期望格式：" + properties.getList().getDateFormat());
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

    private static String firstText(JsonNode node, String... keys)
    {
        if (node == null)
        {
            return null;
        }
        for (String key : keys)
        {
            JsonNode value = node.get(key);
            if (value != null && !value.isNull() && !value.asText().trim().isEmpty()
                    && !"null".equals(value.asText().trim()))
            {
                return value.asText().trim();
            }
        }
        return null;
    }

    private static String firstNonBlank(String... values)
    {
        for (String value : values)
        {
            if (value != null && !value.trim().isEmpty())
            {
                return value.trim();
            }
        }
        return null;
    }
}
