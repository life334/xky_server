package com.xakcch.project.oa;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 使用本机 Chrome 完成 OA 登录并提取 Cookie。
 *
 * <p>直接通过 Chrome DevTools Protocol 通信，不依赖 chromedriver、Selenium 或 Playwright。
 * OA 前端页面自行完成密码加密，本类只负责打开页面、填表、点击登录、识别登录响应和读取 Cookie。</p>
 */
@Component
public class OaBrowserAuthenticator
{
    private static final Logger log = LoggerFactory.getLogger(OaBrowserAuthenticator.class);

    /** 由 Java HttpClient 自行管理的头，不从浏览器请求复制。 */
    private static final Set<String> SKIP_HEADERS = Set.of(
            "cookie", "content-length", "host", "origin", "referer", "content-type",
            "accept-encoding", "connection", "upgrade-insecure-requests");

    private final OaSyncProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private volatile BrowserSession browserSession;

    public OaBrowserAuthenticator(OaSyncProperties properties, ObjectMapper objectMapper)
    {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    /** 获取有效 Cookie；失效时重新启动浏览器登录。 */
    public synchronized BrowserSession authenticate()
    {
        BrowserSession current = browserSession;
        if (current != null && current.getExpireAt() > System.currentTimeMillis())
        {
            return current;
        }
        close();
        OaSyncProperties.Browser config = properties.getLogin().getBrowser();
        Path userDataDir;
        try
        {
            userDataDir = prepareUserDataDir(config);
        }
        catch (IOException ex)
        {
            throw new OaException("创建 OA Chrome 用户目录失败：" + safeMessage(ex), ex);
        }
        Process process = null;
        CdpClient cdp = null;
        try
        {
            process = startChrome(config, userDataDir);
            URI debuggingUri = waitForDebuggingEndpoint(process, userDataDir,
                    config.getPageLoadTimeoutSeconds());
            URI pageUri = findPageWebSocket(debuggingUri);
            cdp = new CdpClient(pageUri, objectMapper);
            cdp.send("Page.enable", objectMapper.createObjectNode());
            cdp.send("Runtime.enable", objectMapper.createObjectNode());
            cdp.send("Network.enable", objectMapper.createObjectNode());
            ObjectNode metrics = objectMapper.createObjectNode();
            metrics.put("width", config.getWindowWidth());
            metrics.put("height", config.getWindowHeight());
            metrics.put("deviceScaleFactor", 1);
            metrics.put("mobile", false);
            cdp.send("Emulation.setDeviceMetricsOverride", metrics);

            AtomicReference<CompletableFuture<String>> loginRequest = new AtomicReference<>();
            AtomicReference<String> loginRequestId = new AtomicReference<>();
            cdp.onEvent("Network.responseReceived", params -> {
                JsonNode response = params.get("response");
                String url = response == null ? "" : response.path("url").asText("");
                if (url.contains(config.getLoginResponsePath()))
                {
                    loginRequestId.set(params.path("requestId").asText(""));
                    loginRequest.set(new CompletableFuture<>());
                }
            });
            cdp.onEvent("Network.loadingFinished", params -> {
                String rid = params.path("requestId").asText("");
                CompletableFuture<String> future = loginRequest.get();
                if (future != null && rid.equals(loginRequestId.get()))
                {
                    future.complete(rid);
                }
            });

            String loginUrl = resolveLoginUrl(config.getLoginUrl());
            log.info("[oa] 启动 Chrome 登录，url={}", maskUrl(loginUrl));
            cdp.send("Page.navigate", objectMapper.createObjectNode().put("url", loginUrl));
            waitForLoginForm(cdp, config);
            fillLoginForm(cdp, config);
            Thread.sleep(300L);
            String clickResult = clickSubmit(cdp, config);
            if (!"clicked".equals(clickResult))
            {
                throw new OaException("OA 登录按钮未找到，请配置 oa.login.browser.submit-selector");
            }

            CompletableFuture<String> requestFuture = waitForLoginRequest(loginRequest, config.getLoginTimeoutSeconds());
            if (requestFuture == null)
            {
                throw new OaException("未捕获到 OA 登录响应，请确认登录页及 login-response-path 配置");
            }
            String requestId;
            try
            {
                requestId = requestFuture.get(config.getLoginTimeoutSeconds(), TimeUnit.SECONDS);
            }
            catch (java.util.concurrent.TimeoutException ex)
            {
                throw new OaException("等待 OA 登录响应超时，请检查账号密码或登录页验证方式", ex);
            }
            String body = null;
            try
            {
                ObjectNode bodyParams = objectMapper.createObjectNode();
                bodyParams.put("requestId", requestId);
                body = cdp.send("Network.getResponseBody", bodyParams).path("body").asText("");
            }
            catch (OaException ex)
            {
                log.warn("[oa] 登录响应体不可用（{}），改用 Cookie 与列表接口校验登录状态", safeMessage(ex));
            }
            if (body != null && !body.isEmpty())
            {
                validateLoginResponse(body, config);
            }

            ObjectNode cookieParams = objectMapper.createObjectNode();
            JsonNode cookies = cdp.send("Network.getAllCookies", cookieParams).path("cookies");
            String cookieHeader = buildCookieHeader(cookies);
            if (cookieHeader.isEmpty())
            {
                throw new OaException("OA 登录后未获取到 Cookie，无法维持会话");
            }
            long expireAt = resolveSessionExpireAt(cookies, config.getSessionTtlSeconds());
            CapturedListRequest captured = captureListRequest(cdp, config);
            BrowserSession session = new BrowserSession(cookieHeader, expireAt, process,
                    captured == null ? new LinkedHashMap<>() : captured.headers,
                    captured == null ? new LinkedHashMap<>() : captured.listParams);
            browserSession = session;
            log.info("[oa] Chrome 登录成功，Cookie 数量={}，动态列表参数={}",
                    cookies.size(), session.getListParams().isEmpty() ? "未捕获" : "已捕获");
            log.warn("[oa] 诊断：浏览器会话动态头 eteamsid={}，ebbusinessid={}，动态列表参数={}",
                    session.getHeaders().get("eteamsid"), session.getHeaders().get("ebbusinessid"),
                    session.getListParams().isEmpty() ? "未捕获" : "已捕获");
            return session;
        }
        catch (OaException ex)
        {
            if (process != null)
            {
                process.destroy();
            }
            close();
            throw ex;
        }
        catch (InterruptedException ex)
        {
            Thread.currentThread().interrupt();
            if (process != null)
            {
                process.destroy();
            }
            close();
            throw new OaException("OA 浏览器登录被中断", ex);
        }
        catch (Exception ex)
        {
            if (process != null)
            {
                process.destroy();
            }
            close();
            throw new OaException("OA 浏览器登录失败：" + safeMessage(ex), ex);
        }
        finally
        {
            if (cdp != null)
            {
                cdp.closeQuietly();
            }
        }
    }

    /** 清除当前会话并关闭 Chrome。 */
    @PreDestroy
    public synchronized void close()
    {
        BrowserSession current = browserSession;
        browserSession = null;
        if (current != null)
        {
            current.getProcess().ifPresent(Process::destroy);
        }
    }

    private Process startChrome(OaSyncProperties.Browser config, Path userDataDir) throws IOException
    {
        List<String> command = new ArrayList<>();
        command.add(resolveChromePath(config));
        if (config.isHeadless())
        {
            command.add("--headless=new");
        }
        command.add("--disable-gpu");
        command.add("--disable-extensions");
        command.add("--no-first-run");
        command.add("--no-default-browser-check");
        command.add("--remote-allow-origins=*");
        command.add("--remote-debugging-port=" + config.getRemoteDebuggingPort());
        command.add("--user-data-dir=" + userDataDir.toAbsolutePath());
        command.add("--window-size=" + config.getWindowWidth() + "," + config.getWindowHeight());
        command.add("about:blank");
        Path output = userDataDir.resolve("chrome-output.log");
        return new ProcessBuilder(command)
                .redirectErrorStream(true)
                .redirectOutput(output.toFile())
                .start();
    }

    private URI waitForDebuggingEndpoint(Process process, Path userDataDir, int timeoutSeconds)
            throws Exception
    {
        Path portFile = userDataDir.resolve("DevToolsActivePort");
        long deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(timeoutSeconds);
        while (System.currentTimeMillis() < deadline)
        {
            if (!process.isAlive())
            {
                throw new OaException("Chrome 启动后立即退出，请检查 chrome-path；诊断日志：" + portFile.getParent());
            }
            if (Files.exists(portFile))
            {
                List<String> lines = Files.readAllLines(portFile, StandardCharsets.UTF_8);
                if (lines.size() >= 2 && !lines.get(0).isBlank())
                {
                    int port = Integer.parseInt(lines.get(0).trim());
                    return URI.create("http://127.0.0.1:" + port);
                }
            }
            Thread.sleep(200L);
        }
        throw new OaException("等待 Chrome 调试端口超时；诊断日志：" + portFile.getParent());
    }

    private URI findPageWebSocket(URI debuggingUri) throws Exception
    {
        HttpRequest request = HttpRequest.newBuilder(debuggingUri.resolve("/json/list"))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200)
        {
            throw new OaException("读取 Chrome 调试目标失败，HTTP " + response.statusCode());
        }
        JsonNode targets = objectMapper.readTree(response.body());
        for (JsonNode target : targets)
        {
            if ("page".equals(target.path("type").asText()))
            {
                String url = target.path("webSocketDebuggerUrl").asText("");
                if (!url.isEmpty())
                {
                    return URI.create(url);
                }
            }
        }
        throw new OaException("Chrome 未返回可用页面目标");
    }

    private void waitForLoginForm(CdpClient cdp, OaSyncProperties.Browser config) throws Exception
    {
        long deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(config.getPageLoadTimeoutSeconds());
        while (System.currentTimeMillis() < deadline)
        {
            String expression = "(function(){return document.readyState==='complete'"
                    + "&&!!document.querySelector(" + json(config.getPasswordSelector()) + ")"
                    + "&&!!document.querySelector(" + json(config.getUsernameSelector()) + ");})()";
            if (Boolean.TRUE.equals(evaluate(cdp, expression)))
            {
                return;
            }
            Thread.sleep(250L);
        }
        throw new OaException("OA 登录页表单加载超时，请检查 login-url、username-selector、password-selector");
    }

    private void fillLoginForm(CdpClient cdp, OaSyncProperties.Browser config) throws Exception
    {
        String userSelector = json(config.getUsernameSelector());
        String passSelector = json(config.getPasswordSelector());
        String username = properties.getLogin().getUsername();
        String password = properties.getLogin().getPassword();

        String check = "(function(){var u=document.querySelector(" + userSelector + ");"
                + "var p=document.querySelector(" + passSelector + ");return !!(u&&p);})()";
        if (!Boolean.TRUE.equals(evaluate(cdp, check)))
        {
            throw new OaException("OA 登录表单填充失败（selector_missing），请检查 username-selector / password-selector 配置");
        }

        fillByInput(cdp, userSelector, username, "填写用户名阶段", "用户名回填值不一致，请检查 username-selector");
        fillByInput(cdp, passSelector, password, "填写密码阶段", "密码回填值不一致，请检查 password-selector");
    }

    /**
     * 用 Chrome 原生输入事件填表：避免手写长 JS 拼接，同时让登录页框架真实感知输入。
     */
    private void fillByInput(CdpClient cdp, String selectorJson, String value, String stage, String mismatch) throws Exception
    {
        String text = value == null ? "" : value;
        try
        {
            evaluate(cdp, "document.querySelector(" + selectorJson + ").focus()");
            ObjectNode input = objectMapper.createObjectNode();
            input.put("text", text);
            cdp.send("Input.insertText", input);
            Object actual = evaluate(cdp, "document.querySelector(" + selectorJson + ").value");
            if (!text.equals(String.valueOf(actual)))
            {
                throw new OaException(mismatch);
            }
        }
        catch (OaException ex)
        {
            throw new OaException("OA 登录表单填充失败（" + stage + "）：" + ex.getMessage(), ex);
        }
    }

    private String clickSubmit(CdpClient cdp, OaSyncProperties.Browser config) throws Exception
    {
        String expression = "(function(){const el=document.querySelector(" + json(config.getSubmitSelector()) + ");"
                + "if(!el)return 'missing';el.scrollIntoView({block:'center'});el.click();return 'clicked';})()";
        return String.valueOf(evaluate(cdp, expression));
    }

    private CompletableFuture<String> waitForLoginRequest(
            AtomicReference<CompletableFuture<String>> loginRequest, int timeoutSeconds) throws InterruptedException
    {
        long deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(timeoutSeconds);
        while (System.currentTimeMillis() < deadline)
        {
            CompletableFuture<String> future = loginRequest.get();
            if (future != null)
            {
                return future;
            }
            Thread.sleep(100L);
        }
        return null;
    }

    /**
     * 打开项目列表页并捕获真实 getListDatas 请求，提取动态业务头和请求体参数。
     *
     * <p>OA 页面的 listId、tableuid、ebbusinessid、eteamsid 等可能随刷新变化，
     * 因此每次重新登录时从浏览器真实请求中同步，避免写死失效。</p>
     */
    private CapturedListRequest captureListRequest(CdpClient cdp, OaSyncProperties.Browser config) throws Exception
    {
        String pageUrl = properties.getList().getPageUrl();
        if (pageUrl == null || pageUrl.isBlank())
        {
            return null;
        }
        String keyword = listPathKeyword();
        AtomicReference<JsonNode> captured = new AtomicReference<>();
        cdp.onEvent("Network.requestWillBeSent", params -> {
            JsonNode request = params.path("request");
            String url = request.path("url").asText("");
            if (captured.get() == null && url.contains(keyword))
            {
                captured.compareAndSet(null, request);
            }
        });
        int waitSeconds = Math.max(10, config.getPageLoadTimeoutSeconds());
        cdp.send("Page.navigate", objectMapper.createObjectNode().put("url", pageUrl.trim()));
        JsonNode request = waitForListRequest(captured, waitSeconds);
        if (request == null)
        {
            log.warn("[oa] 首次打开列表页未捕获到 {} 请求，尝试刷新页面重新捕获", keyword);
            cdp.send("Page.reload", objectMapper.createObjectNode());
            request = waitForListRequest(captured, waitSeconds);
        }
        if (request == null)
        {
            throw new OaException("未捕获到 OA 列表页动态请求（" + keyword + "），无法获取动态 eteamsid/ebbusinessid；"
                    + "请检查 oa.list.page-url 是否可访问且登录后会自动发出列表查询");
        }
        CapturedListRequest result = new CapturedListRequest();
        JsonNode headers = request.path("headers");
        if (headers.isObject())
        {
            headers.fields().forEachRemaining(entry -> {
                String name = entry.getKey().toLowerCase();
                if (!SKIP_HEADERS.contains(name) && !entry.getValue().isNull())
                {
                    result.headers.put(name, entry.getValue().asText());
                }
            });
        }
        String postData = request.path("postData").asText("");
        if (!postData.isBlank())
        {
            try
            {
                JsonNode body = objectMapper.readTree(postData);
                if (body.isObject())
                {
                    body.fields().forEachRemaining(entry -> {
                        JsonNode value = entry.getValue();
                        if (value.isTextual())
                        {
                            result.listParams.put(entry.getKey(), value.asText());
                        }
                        else if (value.isBoolean())
                        {
                            result.listParams.put(entry.getKey(), value.asBoolean());
                        }
                        else if (value.isNumber())
                        {
                            result.listParams.put(entry.getKey(), value.numberValue());
                        }
                        else if (value.isObject() || value.isArray())
                        {
                            result.listParams.put(entry.getKey(), objectMapper.convertValue(value, Object.class));
                        }
                    });
                }
            }
            catch (Exception ex)
            {
                log.warn("[oa] 解析捕获的列表请求体失败，将使用静态兜底参数：{}", safeMessage(ex));
            }
        }
        log.warn("[oa] 捕获到动态业务头：eteamsid={}，ebbusinessid={}，listId={}，tableuid={}",
                result.headers.get("eteamsid"), result.headers.get("ebbusinessid"),
                result.listParams.get("listId"), result.listParams.get("tableuid"));
        return result;
    }

    private JsonNode waitForListRequest(AtomicReference<JsonNode> captured, int waitSeconds) throws InterruptedException
    {
        long deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(waitSeconds);
        while (System.currentTimeMillis() < deadline && captured.get() == null)
        {
            Thread.sleep(100L);
        }
        return captured.get();
    }

    private String listPathKeyword()
    {
        String path = properties.getList().getPath();
        if (path == null || path.isBlank())
        {
            return "getListDatas";
        }
        int question = path.indexOf('?');
        String clean = question >= 0 ? path.substring(0, question) : path;
        int slash = clean.lastIndexOf('/');
        String keyword = slash >= 0 ? clean.substring(slash + 1) : clean;
        return keyword.isBlank() ? "getListDatas" : keyword;
    }

    private void validateLoginResponse(String body, OaSyncProperties.Browser config) throws Exception
    {
        JsonNode root;
        try
        {
            root = objectMapper.readTree(body);
        }
        catch (Exception ex)
        {
            throw new OaException("OA 登录响应不是有效 JSON：" + body.substring(0, Math.min(body.length(), 200)), ex);
        }
        Integer successCode = properties.getLogin().getSuccessCode();
        if (successCode != null)
        {
            String actual = OaApiClient.readPath(root, "code");
            if (actual == null || !actual.equals(String.valueOf(successCode)))
            {
                throw new OaException("OA 登录失败：" + OaApiClient.readPath(root, "msg"));
            }
            return;
        }
        if (root.has("status") && root.get("status").isBoolean())
        {
            if (!root.get("status").asBoolean())
            {
                throw new OaException("OA 登录失败：" + root.path("msg").asText("账号或密码错误"));
            }
            return;
        }
        if (root.has("fail") && root.get("fail").isBoolean())
        {
            if (root.get("fail").asBoolean())
            {
                throw new OaException("OA 登录失败：" + root.path("msg").asText("账号或密码错误"));
            }
            return;
        }
        throw new OaException("无法识别 OA 登录结果，请配置 oa.login.success-code");
    }

    private static String buildCookieHeader(JsonNode cookies)
    {
        List<String> values = new ArrayList<>();
        for (JsonNode cookie : cookies)
        {
            String name = cookie.path("name").asText("");
            String value = cookie.path("value").asText("");
            if (!name.isEmpty())
            {
                values.add(name + "=" + value);
            }
        }
        return String.join("; ", values);
    }

    private static long resolveSessionExpireAt(JsonNode cookies, long ttlSeconds)
    {
        long now = System.currentTimeMillis();
        long expireAt = now + TimeUnit.SECONDS.toMillis(Math.max(60, ttlSeconds));
        for (JsonNode cookie : cookies)
        {
            double expires = cookie.path("expires").asDouble(-1);
            if (expires > 0)
            {
                expireAt = Math.min(expireAt, (long) (expires * 1000));
            }
        }
        return expireAt;
    }

    private Path prepareUserDataDir(OaSyncProperties.Browser config) throws IOException
    {
        if (config.getUserDataDir() != null && !config.getUserDataDir().isBlank())
        {
            Path path = Path.of(config.getUserDataDir()).toAbsolutePath().normalize();
            Files.createDirectories(path);
            return path;
        }
        return Files.createTempDirectory("xky-oa-chrome-");
    }

    private String resolveLoginUrl(String configured)
    {
        if (configured != null && !configured.isBlank())
        {
            return configured.trim();
        }
        String base = properties.getBaseUrl() == null ? "" : properties.getBaseUrl().trim();
        if (base.isEmpty())
        {
            throw new OaException("OA 配置缺失：oa.base-url");
        }
        return base.endsWith("/") ? base : base + "/";
    }

    private static String resolveChromePath(OaSyncProperties.Browser config) throws IOException
    {
        if (config.getChromePath() != null && !config.getChromePath().isBlank())
        {
            Path path = Path.of(config.getChromePath());
            if (!Files.isRegularFile(path))
            {
                throw new OaException("Chrome 路径不存在：" + path);
            }
            return path.toAbsolutePath().toString();
        }
        List<String> candidates = new ArrayList<>();
        String programFiles = System.getenv("ProgramFiles");
        String programFilesX86 = System.getenv("ProgramFiles(x86)");
        String localAppData = System.getenv("LOCALAPPDATA");
        if (programFiles != null)
        {
            candidates.add(programFiles + "\\Google\\Chrome\\Application\\chrome.exe");
        }
        if (programFilesX86 != null)
        {
            candidates.add(programFilesX86 + "\\Google\\Chrome\\Application\\chrome.exe");
        }
        if (localAppData != null)
        {
            candidates.add(localAppData + "\\Google\\Chrome\\Application\\chrome.exe");
        }
        for (String candidate : candidates)
        {
            if (Files.isRegularFile(Path.of(candidate)))
            {
                return candidate;
            }
        }
        throw new OaException("未找到 Chrome，请配置 oa.login.browser.chrome-path");
    }

    private Object evaluate(CdpClient cdp, String expression) throws Exception
    {
        ObjectNode params = objectMapper.createObjectNode();
        params.put("expression", expression);
        params.put("returnByValue", true);
        params.put("awaitPromise", true);
        JsonNode result = cdp.send("Runtime.evaluate", params);
        if (result.has("exceptionDetails"))
        {
            JsonNode detail = result.path("exceptionDetails");
            String desc = detail.path("exception").path("description").asText("");
            String message = desc.isEmpty() ? detail.path("text").asText("") : desc;
            if (message.length() > 500)
            {
                message = message.substring(0, 500);
            }
            throw new OaException("OA 登录页面脚本执行失败：" + message);
        }
        JsonNode value = result.path("result").path("value");
        if (value.isMissingNode() || value.isNull())
        {
            return null;
        }
        if (value.isBoolean())
        {
            return value.asBoolean();
        }
        if (value.isNumber())
        {
            return value.asDouble();
        }
        return value.asText();
    }

    private static String json(String value)
    {
        if (value == null)
        {
            return "\"\"";
        }
        String escaped = value.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
        return "\"" + escaped + "\"";
    }

    private static String maskUrl(String url)
    {
        int query = url.indexOf('?');
        return query >= 0 ? url.substring(0, query) + "?..." : url;
    }

    private static String safeMessage(Exception ex)
    {
        String message = ex.getMessage();
        return message == null ? ex.getClass().getSimpleName() : message;
    }

    /** 最小 CDP 客户端，仅实现当前登录流程需要的目标发现、命令和事件。 */
    private static final class CdpClient
    {
        private final ObjectMapper objectMapper;
        private final WebSocketHolder webSocket;
        private final Map<Long, CompletableFuture<JsonNode>> pending = new ConcurrentHashMap<>();
        private final Map<String, List<java.util.function.Consumer<JsonNode>>> eventHandlers = new ConcurrentHashMap<>();
        private final AtomicLong requestIds = new AtomicLong(1);

        private CdpClient(URI uri, ObjectMapper objectMapper) throws Exception
        {
            this.objectMapper = objectMapper;
            this.webSocket = new WebSocketHolder();
            HttpClient client = HttpClient.newHttpClient();
            java.net.http.WebSocket socket = client.newWebSocketBuilder().buildAsync(uri, new Listener())
                    .get(10, TimeUnit.SECONDS);
            webSocket.set(socket);
        }

        private JsonNode send(String method, JsonNode params) throws Exception
        {
            long id = requestIds.getAndIncrement();
            CompletableFuture<JsonNode> future = new CompletableFuture<>();
            pending.put(id, future);
            ObjectNode request = objectMapper.createObjectNode();
            request.put("id", id);
            request.put("method", method);
            request.set("params", params == null ? objectMapper.createObjectNode() : params);
            try
            {
                webSocket.get().sendText(objectMapper.writeValueAsString(request), true).get(10, TimeUnit.SECONDS);
                return future.get(15, TimeUnit.SECONDS);
            }
            catch (ExecutionException ex)
            {
                Throwable cause = ex.getCause() == null ? ex : ex.getCause();
                throw new OaException("CDP 命令失败：" + method + "，" + cause.getMessage(), cause);
            }
            finally
            {
                pending.remove(id);
            }
        }

        private void onEvent(String method, java.util.function.Consumer<JsonNode> handler)
        {
            eventHandlers.computeIfAbsent(method, key -> new ArrayList<>()).add(handler);
        }

        private void closeQuietly()
        {
            webSocket.get().abort();
        }

        private final class Listener implements java.net.http.WebSocket.Listener
        {
            private final StringBuilder buffer = new StringBuilder();

            @Override
            public void onOpen(java.net.http.WebSocket webSocket)
            {
                webSocket.request(1);
            }

            @Override
            public java.util.concurrent.CompletionStage<?> onText(java.net.http.WebSocket webSocket, CharSequence data, boolean last)
            {
                buffer.append(data);
                if (last)
                {
                    String text = buffer.toString();
                    buffer.setLength(0);
                    try
                    {
                        handle(objectMapper.readTree(text));
                    }
                    catch (Exception ex)
                    {
                        pending.values().forEach(future -> future.completeExceptionally(ex));
                    }
                }
                webSocket.request(1);
                return null;
            }

            @Override
            public void onError(java.net.http.WebSocket webSocket, Throwable error)
            {
                pending.values().forEach(future -> future.completeExceptionally(error));
            }

            private void handle(JsonNode message)
            {
                if (message.has("id"))
                {
                    CompletableFuture<JsonNode> future = pending.remove(message.path("id").asLong());
                    if (future != null)
                    {
                        if (message.has("error"))
                        {
                            future.completeExceptionally(new OaException("CDP 错误：" + message.path("error").path("message").asText()));
                        }
                        else
                        {
                            future.complete(message.path("result"));
                        }
                    }
                    return;
                }
                String method = message.path("method").asText("");
                List<java.util.function.Consumer<JsonNode>> handlers = eventHandlers.get(method);
                if (handlers != null)
                {
                    for (java.util.function.Consumer<JsonNode> handler : handlers)
                    {
                        try
                        {
                            handler.accept(message.path("params"));
                        }
                        catch (Exception ex)
                        {
                            log.warn("[oa] CDP 事件处理失败，method={}", method, ex);
                        }
                    }
                }
            }
        }
    }

    private static final class WebSocketHolder
    {
        private volatile java.net.http.WebSocket value;

        private java.net.http.WebSocket get()
        {
            return value;
        }

        private void set(java.net.http.WebSocket value)
        {
            this.value = value;
        }
    }

    /** 从浏览器真实列表请求中捕获的动态参数。 */
    private static final class CapturedListRequest
    {
        private final Map<String, String> headers = new LinkedHashMap<>();
        private final Map<String, Object> listParams = new LinkedHashMap<>();
    }

    /** 浏览器会话及进程句柄。 */
    public static final class BrowserSession
    {
        private final String cookieHeader;
        private final long expireAt;
        private final Process process;
        private final Map<String, String> headers;
        private final Map<String, Object> listParams;

        private BrowserSession(String cookieHeader, long expireAt, Process process,
                Map<String, String> headers, Map<String, Object> listParams)
        {
            this.cookieHeader = cookieHeader;
            this.expireAt = expireAt;
            this.process = process;
            this.headers = headers == null ? new LinkedHashMap<>() : headers;
            this.listParams = listParams == null ? new LinkedHashMap<>() : listParams;
        }

        public String getCookieHeader()
        {
            return cookieHeader;
        }

        public long getExpireAt()
        {
            return expireAt;
        }

        public java.util.Optional<Process> getProcess()
        {
            return java.util.Optional.ofNullable(process);
        }

        public Map<String, String> getHeaders()
        {
            return headers;
        }

        public Map<String, Object> getListParams()
        {
            return listParams;
        }
    }
}
