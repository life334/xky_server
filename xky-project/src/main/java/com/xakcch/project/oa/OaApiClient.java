package com.xakcch.project.oa;

import java.io.IOException;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * OA JSON 接口客户端。
 *
 * <p>默认按 Token 模式工作，同时保留 Cookie 会话兼容能力；所有地址、字段名、超时和重试次数均来自配置。</p>
 */
@Component
public class OaApiClient
{
    private static final Logger log = LoggerFactory.getLogger(OaApiClient.class);

    private final OaSyncProperties properties;
    private final ObjectMapper objectMapper;
    private final OaBrowserAuthenticator browserAuthenticator;
    private final HttpClient httpClient;
    private final Duration connectTimeout;
    private final Duration readTimeout;

    private String token;
    private long tokenExpireAt;
    private String sessionCookie;
    private long sessionExpireAt;
    private volatile Map<String, String> dynamicHeaders = new LinkedHashMap<>();
    private volatile Map<String, Object> dynamicListParams = new LinkedHashMap<>();

    public OaApiClient(OaSyncProperties properties, ObjectMapper objectMapper,
            OaBrowserAuthenticator browserAuthenticator)
    {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.browserAuthenticator = browserAuthenticator;
        this.connectTimeout = parseDuration(properties.getHttp().getConnectTimeout(), Duration.ofSeconds(5));
        this.readTimeout = parseDuration(properties.getHttp().getReadTimeout(), Duration.ofSeconds(15));
        CookieManager cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .cookieHandler(cookieManager)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    /** 登录并缓存 Token；Token 为空时允许使用 Cookie 会话模式。 */
    public synchronized void authenticate()
    {
        if (isBrowserMode())
        {
            if (sessionCookie == null || sessionCookie.isEmpty() || System.currentTimeMillis() >= sessionExpireAt)
            {
                OaBrowserAuthenticator.BrowserSession session = browserAuthenticator.authenticate();
                sessionCookie = session.getCookieHeader();
                sessionExpireAt = session.getExpireAt();
                dynamicHeaders = new LinkedHashMap<>(session.getHeaders());
                dynamicListParams = new LinkedHashMap<>(session.getListParams());
                if (!dynamicHeaders.containsKey("eteamsid"))
                {
                    throw new OaException("OA 动态请求头缺失 eteamsid，已停止同步以避免使用过期的静态兜底值；"
                            + "请配置 oa.list.page-url 或检查列表页动态请求捕获日志");
                }
            }
            return;
        }
        if (token != null && !token.isEmpty() && System.currentTimeMillis() < tokenExpireAt)
        {
            return;
        }
        try
        {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put(properties.getLogin().getUsernameField(), properties.getLogin().getUsername());
            body.put(properties.getLogin().getPasswordField(), properties.getLogin().getPassword());
            boolean json = properties.getLogin().getContentType() == null
                    || properties.getLogin().getContentType().toLowerCase().contains("json");
            HttpRequest request = baseRequest(properties.getLogin().getPath(), null)
                    .timeout(readTimeout)
                    .method(properties.getLogin().getMethod(),
                            json ? jsonPublisher(body) : formPublisher(body))
                    .header("Content-Type", json ? "application/json" : "application/x-www-form-urlencoded")
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JsonNode root = parseResponse(response, "OA 登录");
            String value = readPath(root, properties.getLogin().getTokenPath());
            token = value == null ? "" : value.trim();
            long ttl = properties.getLogin().getTokenTtlSeconds();
            tokenExpireAt = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(Math.max(60, ttl));
            log.info("[oa] 登录成功，认证方式={}", token.isEmpty() ? "Cookie" : "Token");
        }
        catch (OaException ex)
        {
            throw ex;
        }
        catch (Exception ex)
        {
            throw new OaException("OA 登录失败：" + safeMessage(ex), ex);
        }
    }

    /** 分页获取列表数据。 */
    public JsonNode listPage(int current, int pageSize)
    {
        authenticate();
        ObjectNode body = objectMapper.valueToTree(properties.getList().getRequestTemplate());
        if (body == null)
        {
            body = objectMapper.createObjectNode();
        }
        Map<String, Object> params = dynamicListParams;
        final ObjectNode target = body;
        if (params != null && !params.isEmpty())
        {
            JsonNode dynamic = objectMapper.valueToTree(params);
            if (dynamic != null && dynamic.isObject())
            {
                dynamic.fields().forEachRemaining(entry -> target.set(entry.getKey(), entry.getValue()));
            }
        }
        String currentParam = properties.getList().getCurrentParam();
        if (currentParam != null && !currentParam.isEmpty())
        {
            body.put(currentParam, current);
        }
        if (properties.getList().isSendPageSize())
        {
            String pageSizeParam = properties.getList().getPageSizeParam();
            if (pageSizeParam != null && !pageSizeParam.isEmpty())
            {
                body.put(pageSizeParam, pageSize);
            }
        }
        return postJson(properties.getList().getPath(), null, body);
    }

    /** 获取项目详情。 */
    public JsonNode detail(String formId, String dataId)
    {
        authenticate();
        if (formId == null || formId.isEmpty() || dataId == null || dataId.isEmpty())
        {
            throw new OaException("OA 详情参数不完整：formId/dataId 不能为空");
        }
        Map<String, String> query = new LinkedHashMap<>();
        query.put(properties.getDetail().getFormIdParam(), formId);
        query.put(properties.getDetail().getDataIdParam(), dataId);
        ObjectNode body = objectMapper.valueToTree(properties.getDetail().getRequestTemplate());
        if (body == null || body.size() == 0)
        {
            body = objectMapper.createObjectNode();
            body.put("module", "ebuilderform");
            body.put("terminalType", "PC");
        }
        body.put("dataId", dataId);
        body.put("formId", formId);
        ObjectNode customParam = body.get("customParam") != null && body.get("customParam").isObject()
                ? (ObjectNode) body.get("customParam") : body.putObject("customParam");
        String objId = properties.getDetail().getObjId();
        if (objId == null || objId.isEmpty())
        {
            objId = extractPassId(properties.getList().getPath());
        }
        customParam.put("objId", objId == null || objId.isEmpty() ? formId : objId);
        customParam.put("dataId", dataId);
        Map<String, String> overrides = new LinkedHashMap<>();
        String businessId = properties.getDetail().getBusinessId();
        if (businessId == null || businessId.isEmpty())
        {
            businessId = formId;
        }
        overrides.put("ebbusinessid", businessId);
        return postJson(properties.getDetail().getPath(), query, body, overrides);
    }

    private static String extractPassId(String path)
    {
        if (path == null)
        {
            return null;
        }
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("passid=([^&]+)").matcher(path);
        return matcher.find() ? matcher.group(1) : null;
    }

    private JsonNode postJson(String path, Map<String, String> query, Object body)
    {
        return postJson(path, query, body, null);
    }

    private JsonNode postJson(String path, Map<String, String> query, Object body, Map<String, String> headerOverrides)
    {
        authenticate();
        Exception last = null;
        int attempts = Math.max(1, properties.getHttp().getRetryTimes() + 1);
        for (int i = 0; i < attempts; i++)
        {
            try
            {
                Map<String, String> effectiveQuery = query == null ? new LinkedHashMap<>() : new LinkedHashMap<>(query);
                String queryToken = properties.getLogin().getTokenQueryParam();
                if (queryToken != null && !queryToken.isEmpty() && token != null && !token.isEmpty())
                {
                    effectiveQuery.put(queryToken, token);
                }
                HttpRequest.Builder builder = baseRequest(path, effectiveQuery)
                        .timeout(readTimeout)
                        .POST(jsonPublisher(body));
                applyCustomHeaders(builder);
                if (headerOverrides != null)
                {
                    headerOverrides.forEach((k, v) -> {
                        if (k != null && v != null && !v.isEmpty())
                        {
                            builder.setHeader(k, v);
                        }
                    });
                }
                builder.setHeader("Content-Type", "application/json;charset=UTF-8");
                applyAuth(builder);
                HttpResponse<String> response = httpClient.send(builder.build(),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (response.statusCode() == 401 && properties.getLogin().isRefreshOn401() && i < attempts - 1)
                {
                    invalidateToken();
                    authenticate();
                    continue;
                }
                if (response.statusCode() == 404)
                {
                    java.net.http.HttpRequest actual = builder.build();
                    throw new OaException(path + " HTTP 状态异常：404，诊断 url=" + actual.uri()
                            + "，eteamsid=" + headerOf(actual, "eteamsid")
                            + "，ebbusinessid=" + headerOf(actual, "ebbusinessid"));
                }
                return parseResponse(response, path);
            }
            catch (OaException ex)
            {
                throw ex;
            }
            catch (Exception ex)
            {
                last = ex;
                if (i < attempts - 1)
                {
                    sleepBeforeRetry(i + 1);
                }
            }
        }
        throw new OaException("OA 请求失败：" + path + "，" + safeMessage(last), last);
    }

    private static String headerOf(java.net.http.HttpRequest request, String name)
    {
        return request.headers().firstValue(name).orElse("<空>");
    }

    private HttpRequest.Builder baseRequest(String path, Map<String, String> query)
    {
        String base = properties.getBaseUrl() == null ? "" : properties.getBaseUrl().trim();
        if (base.endsWith("/"))
        {
            base = base.substring(0, base.length() - 1);
        }
        if (path == null || path.isEmpty())
        {
            throw new OaException("OA 接口路径未配置");
        }
        String url = path.startsWith("http://") || path.startsWith("https://") ? path : base + path;
        if (query != null && !query.isEmpty())
        {
            StringBuilder params = new StringBuilder();
            query.forEach((k, v) -> {
                if (v != null)
                {
                    if (params.length() > 0)
                    {
                        params.append('&');
                    }
                    params.append(URLEncoder.encode(k, StandardCharsets.UTF_8))
                            .append('=')
                            .append(URLEncoder.encode(v, StandardCharsets.UTF_8));
                }
            });
            if (params.length() > 0)
            {
                url += (url.contains("?") ? "&" : "?") + params;
            }
        }
        return HttpRequest.newBuilder(URI.create(url)).timeout(readTimeout);
    }

    private void applyCustomHeaders(HttpRequest.Builder builder)
    {
        Map<String, String> headers = properties.getHttp().getHeaders();
        if (headers != null)
        {
            boolean browserMode = isBrowserMode();
            headers.forEach((k, v) -> {
                String key = k == null ? "" : k.trim().toLowerCase();
                if (browserMode && ("eteamsid".equals(key) || "ebbusinessid".equals(key)))
                {
                    return;
                }
                if (k != null && !k.trim().isEmpty() && v != null && !v.isEmpty())
                {
                    builder.setHeader(k.trim(), v);
                }
            });
        }
        Map<String, String> dynamic = dynamicHeaders;
        if (dynamic != null)
        {
            dynamic.forEach((k, v) -> {
                if (k != null && !k.trim().isEmpty() && v != null && !v.isEmpty())
                {
                    builder.setHeader(k.trim(), v);
                }
            });
        }
    }

    private void applyAuth(HttpRequest.Builder builder)
    {
        if (sessionCookie != null && !sessionCookie.isEmpty())
        {
            builder.setHeader("Cookie", sessionCookie);
            return;
        }
        if (token == null || token.isEmpty())
        {
            return;
        }
        String header = properties.getLogin().getTokenHeader();
        if (header != null && !header.isEmpty())
        {
            String prefix = properties.getLogin().getTokenPrefix() == null ? "" : properties.getLogin().getTokenPrefix();
            builder.header(header, prefix + token);
        }
    }

    private JsonNode parseResponse(HttpResponse<String> response, String action)
    {
        String body = response.body() == null ? "" : response.body();
        if (response.statusCode() < 200 || response.statusCode() >= 300)
        {
            throw new OaException(action + " HTTP 状态异常：" + response.statusCode());
        }
        JsonNode root;
        try
        {
            root = objectMapper.readTree(body);
        }
        catch (Exception ex)
        {
            throw new OaException(action + " 返回的不是有效 JSON", ex);
        }
        boolean login = "OA 登录".equals(action);
        String codePath = login ? "code" : properties.getList().getSuccessCodePath();
        String code = readPath(root, codePath);
        Integer expectedCode = login ? properties.getLogin().getSuccessCode() : properties.getList().getSuccessCode();
        if (code != null && !code.isEmpty() && expectedCode != null)
        {
            try
            {
                if (Integer.parseInt(code) != expectedCode)
                {
                    String msg = text(root, "msg");
                    throw new OaException(action + " 业务失败：" + (msg == null ? code : msg));
                }
            }
            catch (NumberFormatException ex)
            {
                throw new OaException(action + " 业务状态码格式错误：" + code);
            }
        }
        return root;
    }

    private HttpRequest.BodyPublisher jsonPublisher(Object body)
    {
        try
        {
            return HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body), StandardCharsets.UTF_8);
        }
        catch (Exception ex)
        {
            throw new OaException("OA 请求体序列化失败", ex);
        }
    }

    private HttpRequest.BodyPublisher formPublisher(Map<String, Object> body)
    {
        StringJoinerText joiner = new StringJoinerText("");
        body.forEach((k, v) -> joiner.add(URLEncoder.encode(k, StandardCharsets.UTF_8) + "="
                + URLEncoder.encode(String.valueOf(v), StandardCharsets.UTF_8)));
        return HttpRequest.BodyPublishers.ofString(joiner.toString(), StandardCharsets.UTF_8);
    }

    private void invalidateToken()
    {
        token = null;
        tokenExpireAt = 0;
        sessionCookie = null;
        sessionExpireAt = 0;
        dynamicHeaders = new LinkedHashMap<>();
        dynamicListParams = new LinkedHashMap<>();
        if (isBrowserMode())
        {
            browserAuthenticator.close();
        }
    }

    private boolean isBrowserMode()
    {
        return "browser".equalsIgnoreCase(properties.getLogin().getMode());
    }

    private void sleepBeforeRetry(int attempt)
    {
        try
        {
            Thread.sleep(Math.min(5000L, attempt * 500L));
        }
        catch (InterruptedException ex)
        {
            Thread.currentThread().interrupt();
        }
    }

    public static String readPath(JsonNode node, String path)
    {
        if (node == null || path == null || path.trim().isEmpty())
        {
            return null;
        }
        JsonNode current = node;
        for (String part : path.trim().split("\\."))
        {
            if (current == null)
            {
                return null;
            }
            if (part.matches("\\[\\d+\\]"))
            {
                int index = Integer.parseInt(part.substring(1, part.length() - 1));
                current = current.isArray() && index < current.size() ? current.get(index) : null;
            }
            else
            {
                current = current.get(part);
            }
        }
        return current == null || current.isNull() ? null : current.asText();
    }

    private static String text(JsonNode node, String path)
    {
        String value = readPath(node, path);
        return value == null ? null : value.substring(0, Math.min(value.length(), 300));
    }

    private static Duration parseDuration(String value, Duration fallback)
    {
        if (value == null || value.trim().isEmpty())
        {
            return fallback;
        }
        String v = value.trim().toLowerCase();
        try
        {
            if (v.endsWith("ms"))
            {
                return Duration.ofMillis(Long.parseLong(v.substring(0, v.length() - 2)));
            }
            if (v.endsWith("s"))
            {
                return Duration.ofSeconds(Long.parseLong(v.substring(0, v.length() - 1)));
            }
            if (v.endsWith("m"))
            {
                return Duration.ofMinutes(Long.parseLong(v.substring(0, v.length() - 1)));
            }
            if (v.endsWith("h"))
            {
                return Duration.ofHours(Long.parseLong(v.substring(0, v.length() - 1)));
            }
            return Duration.parse(v);
        }
        catch (RuntimeException ex)
        {
            return fallback;
        }
    }

    private static String safeMessage(Exception ex)
    {
        if (ex == null)
        {
            return "未知错误";
        }
        String message = ex.getMessage();
        return message == null ? ex.getClass().getSimpleName() : message;
    }

    /** 极简字符串拼接器，避免依赖 Apache Commons。 */
    private static final class StringJoinerText
    {
        private final String separator;
        private final StringBuilder value = new StringBuilder();

        private StringJoinerText(String separator)
        {
            this.separator = separator;
        }

        private void add(String item)
        {
            if (value.length() > 0)
            {
                value.append(separator);
            }
            value.append(item);
        }

        @Override
        public String toString()
        {
            return value.toString();
        }
    }
}
