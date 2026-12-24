package com.xakcch.project.oa;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * OA 项目同步配置。
 *
 * <p>生产环境通过 config/application-oa.yml 外置，修改后重启即可，不需要重新打包。</p>
 */
@Component
@ConfigurationProperties(prefix = "oa")
public class OaSyncProperties
{
    /** 总开关，默认关闭，避免内网首次部署时误触发。 */
    private boolean enabled = false;

    /** OA 根地址，例如 https://oa.example.local。 */
    private String baseUrl;

    private final Login login = new Login();
    private final Http http = new Http();
    private final List list = new List();
    private final Detail detail = new Detail();
    private final Sync sync = new Sync();

    /** 项目字段映射：项目字段名 -> OA fieldId。 */
    private Map<String, String> fieldMapping = new LinkedHashMap<>();

    /** 项目字段映射：项目字段名 -> OA 中文标签，作为 fieldId 映射不到时的兜底。 */
    private Map<String, String> labelMapping = new LinkedHashMap<>();

    /** 同步项目创建人。 */
    private String operator = "oa-sync";

    public boolean isEnabled()
    {
        return enabled;
    }

    public void setEnabled(boolean enabled)
    {
        this.enabled = enabled;
    }

    public String getBaseUrl()
    {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl)
    {
        this.baseUrl = baseUrl;
    }

    public Login getLogin()
    {
        return login;
    }

    public Http getHttp()
    {
        return http;
    }

    public List getList()
    {
        return list;
    }

    public Detail getDetail()
    {
        return detail;
    }

    public Sync getSync()
    {
        return sync;
    }

    public Map<String, String> getFieldMapping()
    {
        return fieldMapping;
    }

    public void setFieldMapping(Map<String, String> fieldMapping)
    {
        this.fieldMapping = fieldMapping;
    }

    public Map<String, String> getLabelMapping()
    {
        return labelMapping;
    }

    public void setLabelMapping(Map<String, String> labelMapping)
    {
        this.labelMapping = labelMapping;
    }

    public String getOperator()
    {
        return operator;
    }

    public void setOperator(String operator)
    {
        this.operator = operator;
    }

    public static class Login
    {
        private String path = "/api/login";
        private String method = "POST";
        private String username;
        private String password;
        private String usernameField = "username";
        private String passwordField = "password";
        private String contentType = "application/json";
        private String tokenPath = "data.token";
        private String tokenHeader = "Authorization";
        private String tokenPrefix = "Bearer ";
        private String tokenQueryParam;
        private long tokenTtlSeconds = 1800;
        private boolean refreshOn401 = true;
        /** http=直接请求登录接口；browser=使用本机 Chrome 登录并提取 Cookie。 */
        private String mode = "http";
        /** 登录业务成功码；为空时根据 status/fail 字段判断。 */
        private Integer successCode;
        private final Browser browser = new Browser();

        public String getPath()
        {
            return path;
        }

        public void setPath(String path)
        {
            this.path = path;
        }

        public String getMethod()
        {
            return method;
        }

        public void setMethod(String method)
        {
            this.method = method;
        }

        public String getUsername()
        {
            return username;
        }

        public void setUsername(String username)
        {
            this.username = username;
        }

        public String getPassword()
        {
            return password;
        }

        public void setPassword(String password)
        {
            this.password = password;
        }

        public String getUsernameField()
        {
            return usernameField;
        }

        public void setUsernameField(String usernameField)
        {
            this.usernameField = usernameField;
        }

        public String getPasswordField()
        {
            return passwordField;
        }

        public void setPasswordField(String passwordField)
        {
            this.passwordField = passwordField;
        }

        public String getContentType()
        {
            return contentType;
        }

        public void setContentType(String contentType)
        {
            this.contentType = contentType;
        }

        public String getTokenPath()
        {
            return tokenPath;
        }

        public void setTokenPath(String tokenPath)
        {
            this.tokenPath = tokenPath;
        }

        public String getTokenHeader()
        {
            return tokenHeader;
        }

        public void setTokenHeader(String tokenHeader)
        {
            this.tokenHeader = tokenHeader;
        }

        public String getTokenPrefix()
        {
            return tokenPrefix;
        }

        public void setTokenPrefix(String tokenPrefix)
        {
            this.tokenPrefix = tokenPrefix;
        }

        public String getTokenQueryParam()
        {
            return tokenQueryParam;
        }

        public void setTokenQueryParam(String tokenQueryParam)
        {
            this.tokenQueryParam = tokenQueryParam;
        }

        public long getTokenTtlSeconds()
        {
            return tokenTtlSeconds;
        }

        public void setTokenTtlSeconds(long tokenTtlSeconds)
        {
            this.tokenTtlSeconds = tokenTtlSeconds;
        }

        public boolean isRefreshOn401()
        {
            return refreshOn401;
        }

        public void setRefreshOn401(boolean refreshOn401)
        {
            this.refreshOn401 = refreshOn401;
        }

        public String getMode()
        {
            return mode;
        }

        public void setMode(String mode)
        {
            this.mode = mode;
        }

        public Integer getSuccessCode()
        {
            return successCode;
        }

        public void setSuccessCode(Integer successCode)
        {
            this.successCode = successCode;
        }

        public Browser getBrowser()
        {
            return browser;
        }
    }

    public static class Browser
    {
        /** 为空时自动查找 Windows 机器上的 Chrome。 */
        private String chromePath;
        /** 为空时在系统临时目录创建独立用户目录。 */
        private String userDataDir;
        private boolean headless = true;
        private int remoteDebuggingPort = 0;
        private int pageLoadTimeoutSeconds = 30;
        private int loginTimeoutSeconds = 30;
        private long sessionTtlSeconds = 1800;
        /** 为空时打开 OA 根地址，由 OA 自行跳转登录页。 */
        private String loginUrl;
        private String usernameSelector = "input[type='text']:not([readonly]):not([disabled])";
        private String passwordSelector = "input[type='password']";
        private String submitSelector = "button[type='submit'],input[type='submit'],button.el-button--primary,.login-btn,.login-button";
        /** 用于捕获登录响应的 URL 关键字。 */
        private String loginResponsePath = "/papi/passport/login/pclogin";
        private int windowWidth = 1365;
        private int windowHeight = 900;

        public String getChromePath()
        {
            return chromePath;
        }

        public void setChromePath(String chromePath)
        {
            this.chromePath = chromePath;
        }

        public String getUserDataDir()
        {
            return userDataDir;
        }

        public void setUserDataDir(String userDataDir)
        {
            this.userDataDir = userDataDir;
        }

        public boolean isHeadless()
        {
            return headless;
        }

        public void setHeadless(boolean headless)
        {
            this.headless = headless;
        }

        public int getRemoteDebuggingPort()
        {
            return remoteDebuggingPort;
        }

        public void setRemoteDebuggingPort(int remoteDebuggingPort)
        {
            this.remoteDebuggingPort = remoteDebuggingPort;
        }

        public int getPageLoadTimeoutSeconds()
        {
            return pageLoadTimeoutSeconds;
        }

        public void setPageLoadTimeoutSeconds(int pageLoadTimeoutSeconds)
        {
            this.pageLoadTimeoutSeconds = pageLoadTimeoutSeconds;
        }

        public int getLoginTimeoutSeconds()
        {
            return loginTimeoutSeconds;
        }

        public void setLoginTimeoutSeconds(int loginTimeoutSeconds)
        {
            this.loginTimeoutSeconds = loginTimeoutSeconds;
        }

        public long getSessionTtlSeconds()
        {
            return sessionTtlSeconds;
        }

        public void setSessionTtlSeconds(long sessionTtlSeconds)
        {
            this.sessionTtlSeconds = sessionTtlSeconds;
        }

        public String getLoginUrl()
        {
            return loginUrl;
        }

        public void setLoginUrl(String loginUrl)
        {
            this.loginUrl = loginUrl;
        }

        public String getUsernameSelector()
        {
            return usernameSelector;
        }

        public void setUsernameSelector(String usernameSelector)
        {
            this.usernameSelector = usernameSelector;
        }

        public String getPasswordSelector()
        {
            return passwordSelector;
        }

        public void setPasswordSelector(String passwordSelector)
        {
            this.passwordSelector = passwordSelector;
        }

        public String getSubmitSelector()
        {
            return submitSelector;
        }

        public void setSubmitSelector(String submitSelector)
        {
            this.submitSelector = submitSelector;
        }

        public String getLoginResponsePath()
        {
            return loginResponsePath;
        }

        public void setLoginResponsePath(String loginResponsePath)
        {
            this.loginResponsePath = loginResponsePath;
        }

        public int getWindowWidth()
        {
            return windowWidth;
        }

        public void setWindowWidth(int windowWidth)
        {
            this.windowWidth = windowWidth;
        }

        public int getWindowHeight()
        {
            return windowHeight;
        }

        public void setWindowHeight(int windowHeight)
        {
            this.windowHeight = windowHeight;
        }
    }

    public static class Http
    {
        private String connectTimeout = "5s";
        private String readTimeout = "15s";
        private int retryTimes = 2;
        /** OA 页面业务请求头，例如 ebbusinessid、eteamsid、langtype、timezoneoffset。 */
        private Map<String, String> headers = new LinkedHashMap<>();

        public Map<String, String> getHeaders()
        {
            return headers;
        }

        public void setHeaders(Map<String, String> headers)
        {
            this.headers = headers == null ? new LinkedHashMap<>() : headers;
        }

        public String getConnectTimeout()
        {
            return connectTimeout;
        }

        public void setConnectTimeout(String connectTimeout)
        {
            this.connectTimeout = connectTimeout;
        }

        public String getReadTimeout()
        {
            return readTimeout;
        }

        public void setReadTimeout(String readTimeout)
        {
            this.readTimeout = readTimeout;
        }

        public int getRetryTimes()
        {
            return retryTimes;
        }

        public void setRetryTimes(int retryTimes)
        {
            this.retryTimes = retryTimes;
        }
    }

    public static class List
    {
        private String path = "/api/ebuilder/form/list/getListDatas";
        /** 项目列表页地址；配置后浏览器登录时自动打开并捕获真实 listId/tableuid 等动态参数。 */
        private String pageUrl;
        private int pageSize = 20;
        private int maxPages = 100;
        private String currentParam = "current";
        private String pageSizeParam = "pageSize";
        /** 列表请求是否显式发送 pageSize；OA 页面若不带该参数可设为 false。 */
        private boolean sendPageSize = true;
        private String dateGroupField = "xmlxsj";
        private String projectCodeField = "xmbh";
        private String dataIdField = "id";
        private String dateFormat = "yyyy-MM-dd";
        private String dataPath = "data.data";
        private String successCodePath = "code";
        private int successCode = 200;
        private Map<String, Object> requestTemplate = new LinkedHashMap<>();

        public String getPath()
        {
            return path;
        }

        public void setPath(String path)
        {
            this.path = path;
        }

        public String getPageUrl()
        {
            return pageUrl;
        }

        public void setPageUrl(String pageUrl)
        {
            this.pageUrl = pageUrl;
        }

        public int getPageSize()
        {
            return pageSize;
        }

        public void setPageSize(int pageSize)
        {
            this.pageSize = pageSize;
        }

        public int getMaxPages()
        {
            return maxPages;
        }

        public void setMaxPages(int maxPages)
        {
            this.maxPages = maxPages;
        }

        public String getCurrentParam()
        {
            return currentParam;
        }

        public void setCurrentParam(String currentParam)
        {
            this.currentParam = currentParam;
        }

        public String getPageSizeParam()
        {
            return pageSizeParam;
        }

        public void setPageSizeParam(String pageSizeParam)
        {
            this.pageSizeParam = pageSizeParam;
        }

        public boolean isSendPageSize()
        {
            return sendPageSize;
        }

        public void setSendPageSize(boolean sendPageSize)
        {
            this.sendPageSize = sendPageSize;
        }

        public String getDateGroupField()
        {
            return dateGroupField;
        }

        public void setDateGroupField(String dateGroupField)
        {
            this.dateGroupField = dateGroupField;
        }

        public String getProjectCodeField()
        {
            return projectCodeField;
        }

        public void setProjectCodeField(String projectCodeField)
        {
            this.projectCodeField = projectCodeField;
        }

        public String getDataIdField()
        {
            return dataIdField;
        }

        public void setDataIdField(String dataIdField)
        {
            this.dataIdField = dataIdField;
        }

        public String getDateFormat()
        {
            return dateFormat;
        }

        public void setDateFormat(String dateFormat)
        {
            this.dateFormat = dateFormat;
        }

        public String getDataPath()
        {
            return dataPath;
        }

        public void setDataPath(String dataPath)
        {
            this.dataPath = dataPath;
        }

        public String getSuccessCodePath()
        {
            return successCodePath;
        }

        public void setSuccessCodePath(String successCodePath)
        {
            this.successCodePath = successCodePath;
        }

        public int getSuccessCode()
        {
            return successCode;
        }

        public void setSuccessCode(int successCode)
        {
            this.successCode = successCode;
        }

        public Map<String, Object> getRequestTemplate()
        {
            return requestTemplate;
        }

        public void setRequestTemplate(Map<String, Object> requestTemplate)
        {
            this.requestTemplate = requestTemplate;
        }
    }

    public static class Detail
    {
        /** 是否调用详情接口补充字段；项目类型二级/三级、工程性质、联系人、电话等仅详情可获取，默认开启。 */
        private boolean enabled = true;
        private String path = "/api/ebuilder/form/form/core/getFormDataAndLayout";
        private String formIdParam = "formId";
        private String dataIdParam = "dataId";
        private String formId;
        /** customParam.objId，通常为列表 passid/cid；为空时自动从 list.path 的 passid 提取。 */
        private String objId;
        /** 详情请求的 ebbusinessid，为空时自动使用 formId。 */
        private String businessId;
        private String formDataPath = "data.formData";
        private String formLayoutPath = "data.columns";
        private String updateTimePath = "data.formData.updateTimeStamp";
        private Map<String, Object> requestTemplate = new LinkedHashMap<>();

        public boolean isEnabled()
        {
            return enabled;
        }

        public void setEnabled(boolean enabled)
        {
            this.enabled = enabled;
        }

        public String getPath()
        {
            return path;
        }

        public void setPath(String path)
        {
            this.path = path;
        }

        public String getFormIdParam()
        {
            return formIdParam;
        }

        public void setFormIdParam(String formIdParam)
        {
            this.formIdParam = formIdParam;
        }

        public String getDataIdParam()
        {
            return dataIdParam;
        }

        public void setDataIdParam(String dataIdParam)
        {
            this.dataIdParam = dataIdParam;
        }

        public String getFormId()
        {
            return formId;
        }

        public void setFormId(String formId)
        {
            this.formId = formId;
        }

        public String getObjId()
        {
            return objId;
        }

        public void setObjId(String objId)
        {
            this.objId = objId;
        }

        public String getBusinessId()
        {
            return businessId;
        }

        public void setBusinessId(String businessId)
        {
            this.businessId = businessId;
        }

        public String getFormDataPath()
        {
            return formDataPath;
        }

        public void setFormDataPath(String formDataPath)
        {
            this.formDataPath = formDataPath;
        }

        public String getFormLayoutPath()
        {
            return formLayoutPath;
        }

        public void setFormLayoutPath(String formLayoutPath)
        {
            this.formLayoutPath = formLayoutPath;
        }

        public String getUpdateTimePath()
        {
            return updateTimePath;
        }

        public void setUpdateTimePath(String updateTimePath)
        {
            this.updateTimePath = updateTimePath;
        }

        public Map<String, Object> getRequestTemplate()
        {
            return requestTemplate;
        }

        public void setRequestTemplate(Map<String, Object> requestTemplate)
        {
            this.requestTemplate = requestTemplate;
        }
    }

    public static class Sync
    {
        private String cron = "0 0 12,23 * * ?";
        private int overlapDays = 1;
        private int detailConcurrency = 3;
        private int maxProjectsPerRun = 500;
        private boolean dryRun = true;
        private String lockKey = "xky:oa:project-sync:lock";
        private long lockTtlSeconds = 1800;

        public String getCron()
        {
            return cron;
        }

        public void setCron(String cron)
        {
            this.cron = cron;
        }

        public int getOverlapDays()
        {
            return overlapDays;
        }

        public void setOverlapDays(int overlapDays)
        {
            this.overlapDays = overlapDays;
        }

        public int getDetailConcurrency()
        {
            return detailConcurrency;
        }

        public void setDetailConcurrency(int detailConcurrency)
        {
            this.detailConcurrency = detailConcurrency;
        }

        public int getMaxProjectsPerRun()
        {
            return maxProjectsPerRun;
        }

        public void setMaxProjectsPerRun(int maxProjectsPerRun)
        {
            this.maxProjectsPerRun = maxProjectsPerRun;
        }

        public boolean isDryRun()
        {
            return dryRun;
        }

        public void setDryRun(boolean dryRun)
        {
            this.dryRun = dryRun;
        }

        public String getLockKey()
        {
            return lockKey;
        }

        public void setLockKey(String lockKey)
        {
            this.lockKey = lockKey;
        }

        public long getLockTtlSeconds()
        {
            return lockTtlSeconds;
        }

        public void setLockTtlSeconds(long lockTtlSeconds)
        {
            this.lockTtlSeconds = lockTtlSeconds;
        }
    }
}
