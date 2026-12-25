package com.github.cocosoys.mc.custompanel.spring.impl;

import static com.github.cocosoys.mc.custompanel.i18n.PanelI18n.t;

import com.github.cocosoys.mc.custompanel.CustomPanel;
import com.github.cocosoys.mc.custompanel.config.PanelConfig;
import com.github.cocosoys.mc.custompanel.config.PanelEnums;
import com.github.cocosoys.mc.custompanel.spring.entity.PanelAction;
import com.github.cocosoys.mc.custompanel.spring.entity.PanelEvent;
import com.github.cocosoys.mc.custompanel.spring.entity.PanelPage;
import com.github.cocosoys.mc.custompanel.spring.entity.PanelRecord;
import com.github.cocosoys.mc.custompanel.spring.entity.vo.ActionDefVO;
import com.github.cocosoys.mc.custompanel.spring.entity.vo.ActionExecuteRequest;
import com.github.cocosoys.mc.custompanel.spring.entity.vo.InlineExecuteRequest;
import com.github.cocosoys.mc.custompanel.spring.service.IPanelActionService;
import com.github.cocosoys.mc.custompanel.util.PanelAuth;
import com.github.cocosoys.mc.soyshttpovermc.HttpOverMcPlugin;
import com.github.cocosoys.mc.soyshttpovermc.api.HttpClientApi;
import com.github.cocosoys.mc.soyshttpovermc.orm.DATA;
import com.github.cocosoys.mc.soyshttpovermc.util.AjaxResult;
import com.github.cocosoys.mc.soyshttpovermc.util.JsonReader;
import com.github.cocosoys.mc.soyshttpovermc.util.JsonWriter;
import com.github.cocosoys.mc.soyshttpovermc.util.PageUtils;
import com.github.cocosoys.mc.soyshttpovermc.util.TableDataInfo;
import com.github.cocosoys.mc.soyshttpovermc.web.ApiInfo;
import com.github.cocosoys.mc.soyshttpovermc.web.HttpResponse;
import com.github.cocosoys.mc.soyshttpovermc.web.gateway.policy.auth.issuer.CredentialPresentation;
import lombok.CustomLog;
import org.bukkit.Bukkit;

import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;

/**
 * 动作定义管理实现：CRUD、所属页面校验、类型合法性校验、按页面级联清理与执行分派。
 *
 * <p>执行分派（{@link #execute}）同步完成并返回真实结果：COMMAND 经主线程派发控制台命令（可能操作世界数据）；
 * HTTP 与 INTERNAL 复用 SOYS {@link HttpClientApi}（出站 {@code sendHttp} / 本地 {@code callLocalApi}）。
 * 动作目标支持 {@code {fieldKey}}、{@code {operator}}、{@code {pageId}}、{@code {recordId}} 占位符插值。</p>
 *
 * <p>动作级权限：{@code panel_action.permission} 非空时，执行前经主插件组合权限服务校验当前凭证
 * 是否持有该节点（端点权限 {@code custompanel-erp:action:execute} 只决定能否调用执行接口，不放宽动作自身约束）；
 * 为空则不额外校验动作级权限（仅依赖执行端点权限与动作自身引擎约束）。</p>
 *
 * <p>持久化经 SOYS {@link DATA} 门面，本插件不实现存储层。</p>
 */
@CustomLog
public class PanelActionServiceImpl implements IPanelActionService {

    private static final long COMMAND_SYNC_TIMEOUT_SECONDS = 10L;
    private static final String PLUGINS_SEGMENT = "/plugins/";

    private final CustomPanel plugin;

    public PanelActionServiceImpl(CustomPanel plugin) {
        this.plugin = plugin;
    }

    @Override
    public AjaxResult types() {
        return AjaxResult.success(PanelEnums.actionTypeOptions());
    }

    @Override
    public TableDataInfo list(Integer pageNum, Integer pageSize, Long pageId, String actionKey, String actionName) {
        List<PanelAction> all = DATA.select(PanelAction.class);
        List<PanelAction> filtered = new ArrayList<>();
        for (PanelAction a : all) {
            if (pageId != null && !pageId.equals(a.getPageId())) {
                continue;
            }
            if (!contains(a.getActionKey(), actionKey)) {
                continue;
            }
            if (!contains(a.getActionName(), actionName)) {
                continue;
            }
            filtered.add(a);
        }
        filtered.sort(Comparator.comparing(PanelAction::getSortOrder, Comparator.nullsLast(Integer::compareTo))
                .thenComparing(PanelAction::getActionId, Comparator.nullsLast(Long::compareTo)));
        List<Object> rows = new ArrayList<>();
        for (PanelAction a : filtered) {
            rows.add(toVO(a));
        }
        return PageUtils.page(rows, pageNum, pageSize);
    }

    @Override
    public AjaxResult detail(Long actionId) {
        PanelAction a = actionId == null ? null : DATA.get(PanelAction.class, actionId);
        if (a == null) {
            return AjaxResult.error(t("custompanel.action.not-found", "动作不存在"));
        }
        return AjaxResult.success(toVO(a));
    }

    @Override
    public AjaxResult add(PanelAction action, CredentialPresentation credential) {
        if (action == null) {
            return AjaxResult.error(t("custompanel.action.key-empty", "动作键不能为空"));
        }
        String key = action.getActionKey() == null ? "" : action.getActionKey().trim();
        String name = action.getActionName() == null ? "" : action.getActionName().trim();
        if (key.isEmpty()) {
            return AjaxResult.error(t("custompanel.action.key-empty", "动作键不能为空"));
        }
        if (name.isEmpty()) {
            return AjaxResult.error(t("custompanel.action.name-empty", "动作名称不能为空"));
        }
        String type = action.getActionType() == null || action.getActionType().trim().isEmpty()
                ? PanelAction.ActionType.COMMAND : action.getActionType().trim().toUpperCase();
        if (!PanelAction.ActionType.valid(type)) {
            return AjaxResult.error(t("custompanel.action.type-invalid", "动作类型非法（{0}）", String.join(" / ", PanelAction.ActionType.values())));
        }
        if (action.getPageId() == null || DATA.get(PanelPage.class, action.getPageId()) == null) {
            return AjaxResult.error(t("custompanel.common.page-not-found", "所属页面不存在"));
        }
        // 同页动作键唯一（忽略大小写）：重复会导致按钮冲突与执行歧义
        if (findByKey(action.getPageId(), key, null) != null) {
            return AjaxResult.error(t("custompanel.action.key-exists", "动作键已存在"));
        }
        PanelAction a = new PanelAction();
        a.setPageId(action.getPageId());
        a.setActionKey(key);
        a.setActionName(name);
        a.setActionType(type);
        a.setActionTarget(action.getActionTarget() == null ? "" : action.getActionTarget());
        a.setConfirm(action.getConfirm() == null || action.getConfirm().isEmpty() ? "0" : action.getConfirm());
        a.setPermission(action.getPermission() == null ? "" : action.getPermission());
        a.setSortOrder(action.getSortOrder() == null ? 0 : action.getSortOrder());
        a.setRemark(action.getRemark() == null ? "" : action.getRemark());
        a.setCreateTime(new Date());
        a.setCreateBy(PanelAuth.currentPlayer(credential));
        DATA.insert(a);
        return AjaxResult.success(t("custompanel.common.add-success", "新增成功"), toVO(a));
    }

    @Override
    public AjaxResult update(Long actionId, PanelAction action, CredentialPresentation credential) {
        if (actionId == null) {
            return AjaxResult.error(t("custompanel.action.missing-actionId", "缺少 actionId"));
        }
        PanelAction a = DATA.get(PanelAction.class, actionId);
        if (a == null) {
            return AjaxResult.error(t("custompanel.action.not-found", "动作不存在"));
        }
        // 目标页面：更新请求携带新 pageId 则以其为准（须存在），否则沿用当前记录所属页
        Long targetPageId = a.getPageId();
        if (action.getPageId() != null && !action.getPageId().equals(a.getPageId())) {
            if (DATA.get(PanelPage.class, action.getPageId()) == null) {
                return AjaxResult.error(t("custompanel.common.page-not-found", "所属页面不存在"));
            }
            targetPageId = action.getPageId();
        }
        // 目标动作键：请求携带非空 actionKey 则以其为准，否则沿用原键
        boolean keyChanged = action.getActionKey() != null && !action.getActionKey().trim().isEmpty()
                && !action.getActionKey().trim().equals(a.getActionKey());
        String targetKey = keyChanged ? action.getActionKey().trim() : a.getActionKey();
        // 同页动作键唯一（忽略大小写，排除自身）：键或所属页变化都要重新校验，
        // 否则“只换页不改键”可把重复键搬进目标页
        if (keyChanged || !Objects.equals(targetPageId, a.getPageId())) {
            if (findByKey(targetPageId, targetKey, actionId) != null) {
                return AjaxResult.error(t("custompanel.action.key-exists", "动作键已存在"));
            }
        }
        if (keyChanged) {
            a.setActionKey(targetKey);
        }
        if (action.getActionName() != null && !action.getActionName().trim().isEmpty()) {
            a.setActionName(action.getActionName().trim());
        }
        if (action.getActionType() != null && !action.getActionType().trim().isEmpty()) {
            String type = action.getActionType().trim().toUpperCase();
            if (!PanelAction.ActionType.valid(type)) {
                return AjaxResult.error(t("custompanel.action.type-invalid", "动作类型非法（{0}）", String.join(" / ", PanelAction.ActionType.values())));
            }
            a.setActionType(type);
        }
        if (action.getActionTarget() != null) {
            a.setActionTarget(action.getActionTarget());
        }
        if (action.getConfirm() != null && !action.getConfirm().isEmpty()) {
            a.setConfirm(action.getConfirm());
        }
        if (action.getPermission() != null) {
            a.setPermission(action.getPermission());
        }
        if (action.getSortOrder() != null) {
            a.setSortOrder(action.getSortOrder());
        }
        if (action.getRemark() != null) {
            a.setRemark(action.getRemark());
        }
        a.setPageId(targetPageId);
        a.setUpdateTime(new Date());
        a.setUpdateBy(PanelAuth.currentPlayer(credential));
        DATA.updateById(a);
        return AjaxResult.success(t("custompanel.common.edit-success", "修改成功"), toVO(a));
    }

    @Override
    public AjaxResult remove(String actionIds, CredentialPresentation credential) {
        if (actionIds == null || actionIds.trim().isEmpty()) {
            return AjaxResult.error(t("custompanel.action.missing-actionId", "缺少 actionId"));
        }
        Set<Long> targetIds = new LinkedHashSet<>();
        for (String id : actionIds.split(",")) {
            if (id.trim().isEmpty()) {
                continue;
            }
            Long aid = parseId(id);
            if (aid != null) {
                targetIds.add(aid);
            }
        }
        // 引用保护：任一待删动作仍被事件绑定时整体拒绝（一条都不删），避免产生指向不存在动作的事件
        if (!targetIds.isEmpty()) {
            int refCount = 0;
            for (PanelEvent e : DATA.select(PanelEvent.class)) {
                if (e.getActionId() != null && targetIds.contains(e.getActionId())) {
                    refCount++;
                }
            }
            if (refCount > 0) {
                return AjaxResult.error(t("custompanel.action.referenced-by-events",
                        "动作已被 {0} 个事件引用，请先解绑或删除对应事件", refCount));
            }
        }
        for (Long aid : targetIds) {
            DATA.deleteById(PanelAction.class, aid);
        }
        return AjaxResult.success(t("custompanel.common.delete-success", "删除成功"), null);
    }

    @Override
    public int removeByPageId(Long pageId) {
        if (pageId == null) {
            return 0;
        }
        int n = 0;
        for (PanelAction a : DATA.select(PanelAction.class)) {
            if (pageId.equals(a.getPageId()) && a.getActionId() != null) {
                DATA.deleteById(PanelAction.class, a.getActionId());
                n++;
            }
        }
        return n;
    }

    @Override
    public List<ActionDefVO> listByPageId(Long pageId) {
        if (pageId == null) {
            return new ArrayList<>();
        }
        List<ActionDefVO> rows = new ArrayList<>();
        for (PanelAction a : DATA.select(PanelAction.class)) {
            if (pageId.equals(a.getPageId())) {
                rows.add(toVO(a));
            }
        }
        rows.sort(Comparator.comparing(ActionDefVO::getSortOrder, Comparator.nullsLast(Integer::compareTo))
                .thenComparing(ActionDefVO::getActionId, Comparator.nullsLast(Long::compareTo)));
        return rows;
    }

    @Override
    public AjaxResult execute(Long actionId, ActionExecuteRequest request, CredentialPresentation credential) {
        PanelAction a = actionId == null ? null : DATA.get(PanelAction.class, actionId);
        if (a == null) {
            return AjaxResult.error(t("custompanel.action.not-found", "动作不存在"));
        }
        // 动作级权限：配置了 permission 时必须由当前凭证持有；未配置则不额外校验动作级权限
        Boolean granted = actionPermissionGranted(a, credential);
        if (granted == null) {
            return AjaxResult.errorT(503, "custompanel.action.permission-service-unavailable",
                    "权限服务不可用，无法校验动作权限");
        }
        if (!granted) {
            return AjaxResult.forbiddenT("custompanel.action.permission-denied", "无执行该动作的权限");
        }
        Map<String, String> context = buildContext(request == null ? null : request.getParams(),
                request == null ? null : request.getRecordId(), a.getPageId(), credential);
        String type = a.getActionType() == null ? PanelAction.ActionType.COMMAND : a.getActionType();
        if (PanelAction.ActionType.COMMAND.equals(type)) {
            return executeCommand(a, context);
        }
        if (PanelAction.ActionType.HTTP.equals(type)) {
            return executeHttp(httpClient(), a, context);
        }
        if (PanelAction.ActionType.INTERNAL.equals(type)) {
            return executeInternal(httpClient(), registeredApis(), pluginName(), a, context, credential);
        }
        return AjaxResult.error(t("custompanel.action.type-invalid", "动作类型非法（{0}）", String.join(" / ", PanelAction.ActionType.values())));
    }

    @Override
    public AjaxResult executeInline(InlineExecuteRequest request, CredentialPresentation credential) {
        if (request == null) {
            return AjaxResult.error(t("custompanel.inline.empty", "内联命令请求不能为空"));
        }
        String type = request.getType() == null ? "" : request.getType().trim().toUpperCase();
        if (!INLINE_TYPE.valid(type)) {
            return AjaxResult.error(t("custompanel.inline.type-invalid",
                    "内联类型非法（仅 {0}，COMMAND 动作请通过绑定动作执行）",
                    String.join(" / ", PanelEvent.InlineType.values())));
        }
        String target = request.getTarget();
        if (target == null || target.trim().isEmpty()) {
            return AjaxResult.error(t("custompanel.action.target-empty", "动作目标不能为空"));
        }
        int bytes = target.getBytes(StandardCharsets.UTF_8).length;
        int max = maxInlineTargetBytes();
        if (bytes > max) {
            return AjaxResult.error(t("custompanel.inline.target-too-large",
                    "内联命令超限（上限 {0} 字节，当前 {1}）", max, bytes));
        }
        // 内联命令不落库：构造临时动作作为执行引擎载体，复用插值 / SSRF / 审计；端点权限由 custompanel-erp:action:execute 统一拦截
        Map<String, String> context = buildContext(request.getParams(), request.getRecordId(),
                request.getPageId(), credential);
        PanelAction holder = new PanelAction();
        holder.setActionKey("inline");
        holder.setActionType(type);
        holder.setActionTarget(target);
        AjaxResult dispatched = PanelAction.ActionType.HTTP.equals(type)
                ? executeHttp(httpClient(), holder, context)
                : executeInternal(httpClient(), registeredApis(), pluginName(), holder, context, credential);
        if (AjaxResult.SUCCESS == dispatched.getCode()) {
            log.infoT("custompanel.log.inline-executed", "内联命令已执行 -> type {0}, target {1}, pageId {2}",
                    type, target, String.valueOf(request.getPageId()));
        } else {
            log.warnT("custompanel.log.action-execute-failed", "动作执行异常 -> {0}，原因：{1}",
                    "inline-" + type, dispatched.getMsg());
        }
        return dispatched;
    }

    /** 内联类型白名单：COMMAND 不在其列（必须绑定已有 action），取值委托 {@link PanelEvent.InlineType} 单源。 */
    public static final class INLINE_TYPE {
        private INLINE_TYPE() {
        }

        public static boolean valid(String type) {
            return PanelEvent.InlineType.valid(type);
        }
    }

    // ===== 执行引擎（同步执行，返回真实结果） =====

    /** 构建插值上下文：请求参数与记录 dataJson 补充，权威字段（operator/player/pageId/recordId）由服务端覆盖。 */
    private Map<String, String> buildContext(Map<String, String> params, Long recordId, Long pageId,
                                             CredentialPresentation credential) {
        Map<String, Object> recordData = null;
        if (recordId != null) {
            try {
                PanelRecord rec = DATA.get(PanelRecord.class, recordId);
                if (rec != null && rec.getDataJson() != null && !rec.getDataJson().trim().isEmpty()) {
                    recordData = JsonReader.parseObject(rec.getDataJson());
                }
            } catch (Exception ignored) {
                // 记录 JSON 解析失败不影响动作执行（仅少一个插值来源）
            }
        }
        String operator = null;
        try {
            operator = PanelAuth.currentPlayer(credential);
        } catch (Exception ignored) {
            // 无玩家主体或权限上下文缺失时 operator/player 置空串，绝不留伪造值
        }
        return assembleContext(params, recordData, pageId, recordId, operator);
    }

    /**
     * 纯函数上下文装配（便于单元测试）：params 优先，recordData 同名不覆盖；
     * 最后清除并权威覆写 operator/player/pageId/recordId，杜绝调用方在 params 中伪造玩家身份。
     */
    static Map<String, String> assembleContext(Map<String, String> params, Map<String, Object> recordData,
                                               Long pageId, Long recordId, String operator) {
        Map<String, String> context = new LinkedHashMap<>();
        if (params != null) {
            for (Map.Entry<String, String> e : params.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    context.put(e.getKey(), e.getValue());
                }
            }
        }
        if (recordData != null) {
            for (Map.Entry<String, Object> e : recordData.entrySet()) {
                if (e.getKey() != null && e.getValue() != null && !context.containsKey(e.getKey())) {
                    context.put(e.getKey(), String.valueOf(e.getValue()));
                }
            }
        }
        context.remove("operator");
        context.remove("player");
        context.put("operator", operator == null ? "" : operator);
        context.put("player", operator == null ? "" : operator);
        if (pageId != null) {
            context.put("pageId", String.valueOf(pageId));
        }
        if (recordId != null) {
            context.put("recordId", String.valueOf(recordId));
        }
        return context;
    }

    private int maxInlineTargetBytes() {
        return plugin == null ? PanelConfig.DEFAULT_MAX_INLINE_TARGET_BYTES
                : plugin.getConfig().getInt(PanelConfig.KEY_MAX_INLINE_TARGET_BYTES,
                        PanelConfig.DEFAULT_MAX_INLINE_TARGET_BYTES);
    }

    /** 占位符插值：target 中 {@code {key}} ← context.get(key)；未命中保留原样，null 值按空串替换。 */
    static String interpolate(String target, Map<String, String> context) {
        if (target == null || target.isEmpty()) {
            return "";
        }
        String out = target;
        if (context == null) {
            return out;
        }
        for (Map.Entry<String, String> e : context.entrySet()) {
            String placeholder = "{" + e.getKey() + "}";
            if (e.getKey() != null && out.contains(placeholder)) {
                out = out.replace(placeholder, e.getValue() == null ? "" : e.getValue());
            }
        }
        return out;
    }

    /**
     * URL 场景占位符插值（HTTP URL / INTERNAL 路径）：替换值做 UTF-8 URL 编码，
     * 避免中文、空格、{@code &}、{@code =}、换行等破坏 URL query 或路径段（方法头与结构字符不编码）。
     */
    static String interpolateUrl(String target, Map<String, String> context) {
        if (target == null || target.isEmpty() || context == null) {
            return target == null ? "" : target;
        }
        String out = target;
        for (Map.Entry<String, String> e : context.entrySet()) {
            String key = e.getKey();
            String placeholder = "{" + key + "}";
            if (key != null && !key.isEmpty() && out.contains(placeholder)) {
                out = out.replace(placeholder, urlEncode(e.getValue() == null ? "" : e.getValue()));
            }
        }
        return out;
    }

    private static String urlEncode(String s) {
        try {
            return java.net.URLEncoder.encode(s, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return s;
        }
    }

    /** 解析 "METHOD target"；支持 GET/POST/PUT/DELETE/PATCH/HEAD/OPTIONS，无方法前缀默认 GET。 */
    static String[] splitMethodTarget(String target) {
        if (target == null || target.trim().isEmpty()) {
            return null;
        }
        String t = target.trim();
        int sp = t.indexOf(' ');
        if (sp <= 0) {
            return new String[]{"GET", t};
        }
        String head = t.substring(0, sp).trim().toUpperCase();
        if ("GET".equals(head) || "POST".equals(head) || "PUT".equals(head) || "DELETE".equals(head)
                || "PATCH".equals(head) || "HEAD".equals(head) || "OPTIONS".equals(head)) {
            String rest = t.substring(sp + 1).trim();
            return rest.isEmpty() ? null : new String[]{head, rest};
        }
        return new String[]{"GET", t};
    }

    /** 请求体：GET/HEAD 不带体；其余方法把上下文序列化为 UTF-8 JSON。 */
    static byte[] requestBodyFor(String method, Map<String, String> context) {
        if ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method)) {
            return null;
        }
        return JsonWriter.write(context == null ? new HashMap<String, String>() : context)
                .getBytes(StandardCharsets.UTF_8);
    }

    /** COMMAND：切到主线程同步派发控制台命令并等待真实结果（兼容带 / 或不带 / 的命令串）。 */
    private AjaxResult executeCommand(PanelAction a, Map<String, String> context) {
        String interpolated = interpolate(a.getActionTarget(), context).trim();
        final String cmd = interpolated.startsWith("/") ? interpolated.substring(1).trim() : interpolated;
        if (cmd.isEmpty()) {
            return AjaxResult.error(t("custompanel.action.target-empty", "动作目标不能为空"));
        }
        try {
            boolean ok;
            if (plugin == null || Bukkit.isPrimaryThread()) {
                ok = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
            } else {
                Future<Boolean> future = Bukkit.getScheduler().callSyncMethod(plugin, new Callable<Boolean>() {
                    @Override
                    public Boolean call() {
                        return Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
                    }
                });
                try {
                    ok = Boolean.TRUE.equals(future.get(COMMAND_SYNC_TIMEOUT_SECONDS, TimeUnit.SECONDS));
                } catch (TimeoutException te) {
                    future.cancel(false);
                    return AjaxResult.error(t("custompanel.action.command-timeout",
                            "命令执行超时（超过 {0} 秒）", COMMAND_SYNC_TIMEOUT_SECONDS));
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return AjaxResult.error(t("custompanel.action.command-failed", "命令执行异常：{0}", "已中断"));
                } catch (ExecutionException ee) {
                    Throwable cause = ee.getCause() == null ? ee : ee.getCause();
                    log.warnT("custompanel.log.action-execute-failed", "动作执行异常 -> {0}，原因：{1}",
                            a.getActionKey(), String.valueOf(cause.getMessage()));
                    return AjaxResult.error(t("custompanel.action.command-failed", "命令执行异常：{0}",
                            String.valueOf(cause.getMessage())));
                }
            }
            log.infoT("custompanel.log.action-executed", "动作已执行 -> {0}（COMMAND），命令：{1}，结果：{2}",
                    a.getActionKey(), cmd, ok ? "OK" : "REJECTED");
            if (!ok) {
                return AjaxResult.error(t("custompanel.action.command-rejected",
                        "命令未生效（未知命令或被取消）：{0}", cmd));
            }
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("dispatched", true);
            data.put("command", cmd);
            return AjaxResult.success(t("custompanel.action.command-success", "命令已执行：{0}", cmd), data);
        } catch (Exception e) {
            log.warnT("custompanel.log.action-execute-failed", "动作执行异常 -> {0}，原因：{1}",
                    a.getActionKey(), String.valueOf(e.getMessage()));
            return AjaxResult.error(t("custompanel.action.command-failed", "命令执行异常：{0}", String.valueOf(e.getMessage())));
        }
    }

    /**
     * HTTP：同步调用 SOYS 出站客户端并返回真实状态与响应体。
     * 安全约束：协议与 SSRF 在同步阶段全部拦截（拒绝则不发包）；外网调用不透传任何调用者凭证。
     */
    AjaxResult executeHttp(HttpClientApi client, PanelAction a, Map<String, String> context) {
        String target = interpolateUrl(a.getActionTarget(), context);
        String[] parts = splitMethodTarget(target);
        if (parts == null) {
            return AjaxResult.error(t("custompanel.action.target-empty", "动作目标不能为空"));
        }
        String method = parts[0];
        String url = parts[1];
        if (!(url.regionMatches(true, 0, "http://", 0, 7) || url.regionMatches(true, 0, "https://", 0, 8))) {
            return AjaxResult.error(t("custompanel.action.http-url-invalid", "HTTP 动作目标必须是 http/https URL"));
        }
        if (isLiteralLoopback(url) || isPrivateResolvedHost(url)) {
            log.warnT("custompanel.log.action-execute-failed", "动作执行拒绝（SSRF 防护）-> {0}，URL：{1}",
                    a.getActionKey(), url);
            return AjaxResult.error(t("custompanel.action.http-url-blocked", "HTTP 动作目标被安全策略拒绝（内网/环回地址）"));
        }
        if (client == null) {
            return AjaxResult.error(t("custompanel.action.client-unavailable", "HTTP 客户端不可用（SOYSHTTPOverMC 未就绪）"));
        }
        Map<String, String> headers = new LinkedHashMap<>();
        byte[] body = requestBodyFor(method, context);
        if (body != null && body.length > 0) {
            headers.put("Content-Type", "application/json; charset=UTF-8");
        }
        HttpResponse resp;
        try {
            resp = client.sendHttp(method, url, headers, body);
        } catch (Exception e) {
            log.warnT("custompanel.log.action-execute-failed", "动作执行异常 -> {0}，原因：{1}",
                    a.getActionKey(), String.valueOf(e.getMessage()));
            return AjaxResult.error(t("custompanel.action.http-error", "HTTP 请求异常：{0}", String.valueOf(e.getMessage())));
        }
        if (resp == null) {
            return AjaxResult.error(t("custompanel.action.http-error", "HTTP 请求异常：{0}", "无响应"));
        }
        int status = resp.getStatus();
        String text = resp.bodyAsString();
        log.infoT("custompanel.log.action-executed", "动作已执行 -> {0}（HTTP），URL：{1}，状态：{2}",
                a.getActionKey(), url, status);
        if (status >= 200 && status < 300) {
            Object payload = null;
            if (text != null && !text.trim().isEmpty()) {
                try {
                    payload = JsonReader.parse(text);
                } catch (Exception ignored) {
                    payload = text;
                }
            }
            return AjaxResult.success(t("custompanel.action.http-success", "HTTP 调用成功（状态码 {0}）", status), payload);
        }
        // 上游非 2xx 统一映射为 502（避免上游 401 触发前端重新登录弹窗），msg 带状态码与截断响应摘要
        return AjaxResult.error(502, t("custompanel.action.http-upstream-failed",
                "外部 HTTP 返回状态码 {0}：{1}", status, abbreviate(text, 200)));
    }

    /**
     * INTERNAL：同步本地分发到已注册接口（带路由预检与调用者凭证头还原），原样返回内层 AjaxResult。
     * 路径支持裸逻辑路径（自动匹配本插件 {@code /api/plugins/<owner>/...}）、带 {@code /api} 全路径或 {@code INTERNAL:} 前缀。
     */
    AjaxResult executeInternal(HttpClientApi client, List<ApiInfo> endpoints, String pluginName,
                               PanelAction a, Map<String, String> context, CredentialPresentation credential) {
        if (client == null) {
            return AjaxResult.error(t("custompanel.action.client-unavailable", "HTTP 客户端不可用（SOYSHTTPOverMC 未就绪）"));
        }
        String target = interpolateUrl(a.getActionTarget(), context).trim();
        if (target.regionMatches(true, 0, "INTERNAL:", 0, 9)) {
            target = target.substring(9).trim();
        }
        String[] parts = splitMethodTarget(target);
        if (parts == null) {
            return AjaxResult.error(t("custompanel.action.target-empty", "动作目标不能为空"));
        }
        String method = parts[0];
        String rawPath = parts[1];
        if (!rawPath.startsWith("/")) {
            return AjaxResult.error(t("custompanel.action.internal-path-invalid", "INTERNAL 动作目标必须是 / 开头的逻辑路径"));
        }
        String apiPrefix = "/api";
        try {
            String p = client.getApiPrefix();
            if (p != null && !p.trim().isEmpty()) {
                apiPrefix = p.trim();
            }
        } catch (Exception ignored) {
            // 取不到 apiPrefix 时用标准 /api
        }
        LocalRoute route = resolveLocalEndpoint(method, rawPath, apiPrefix, pluginName, endpoints);
        if (!route.found) {
            return AjaxResult.error(404, t("custompanel.action.internal-route-not-found",
                    "内部接口不存在或方法不匹配：{0} {1}", method, rawPath));
        }
        Map<String, String> headers = credentialHeaders(credential);
        byte[] body = requestBodyFor(method, context);
        if (body != null && body.length > 0) {
            headers.put("Content-Type", "application/json; charset=UTF-8");
        }
        Object result;
        try {
            result = client.callLocalApi(method, route.path, headers, body);
        } catch (Exception e) {
            log.warnT("custompanel.log.action-execute-failed", "动作执行异常 -> {0}，原因：{1}",
                    a.getActionKey(), String.valueOf(e.getMessage()));
            return AjaxResult.error(t("custompanel.action.internal-call-failed",
                    "内部接口调用失败：{0}", String.valueOf(e.getMessage())));
        }
        AjaxResult converted = convertInternalResult(result);
        if (AjaxResult.SUCCESS == converted.getCode()) {
            log.infoT("custompanel.log.action-executed", "动作已执行 -> {0}（INTERNAL），路径：{1}，结果：OK",
                    a.getActionKey(), route.path);
        } else {
            log.warnT("custompanel.log.action-execute-failed", "动作执行异常 -> {0}，原因：INTERNAL {1} 返回 code={2}，{3}",
                    a.getActionKey(), route.path, converted.getCode(), converted.getMsg());
        }
        return converted;
    }

    /** 把调用者 CredentialPresentation 还原为本地分发可识别的 HTTP 头（仅供本机 INTERNAL 使用）。 */
    static Map<String, String> credentialHeaders(CredentialPresentation credential) {
        Map<String, String> headers = new LinkedHashMap<>();
        if (credential == null) {
            return headers;
        }
        String apiKey = credential.getApiKey();
        if (apiKey != null && !apiKey.trim().isEmpty()) {
            headers.put("X-API-Key", apiKey.trim());
        }
        String bearer = credential.getBearer();
        if (bearer != null && !bearer.trim().isEmpty()) {
            headers.put("Authorization", "Bearer " + bearer.trim());
        } else if (credential.getBasicUser() != null && !credential.getBasicUser().trim().isEmpty()) {
            String raw = credential.getBasicUser() + ":" + (credential.getBasicPass() == null ? "" : credential.getBasicPass());
            headers.put("Authorization", "Basic " + Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8)));
        }
        Map<String, String> cookies = credential.getCookies();
        if (cookies != null && !cookies.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> e : cookies.entrySet()) {
                if (e.getKey() == null || e.getKey().isEmpty() || e.getValue() == null) {
                    continue;
                }
                if (sb.length() > 0) {
                    sb.append("; ");
                }
                sb.append(e.getKey()).append('=').append(e.getValue());
            }
            if (sb.length() > 0) {
                headers.put("Cookie", sb.toString());
            }
        }
        return headers;
    }

    /** 本地路由解析结果（不可变）。 */
    static final class LocalRoute {
        final boolean found;
        final String path;

        LocalRoute(boolean found, String path) {
            this.found = found;
            this.path = path;
        }
    }

    /**
     * 纯函数路由预检与路径解析：按候选顺序在已注册端点快照中找「方法 + 路径模板」匹配项，
     * 命中则返回其注册路径（具体路径，非模板）并拼接原 query；找不到返回 {@code found=false}。
     */
    static LocalRoute resolveLocalEndpoint(String method, String rawPath, String apiPrefix,
                                           String pluginName, List<ApiInfo> endpoints) {
        if (rawPath == null || endpoints == null || endpoints.isEmpty()) {
            return new LocalRoute(false, "");
        }
        String m = method == null || method.trim().isEmpty() ? "GET" : method.trim().toUpperCase();
        String query = "";
        String pathPart = rawPath.trim();
        int q = pathPart.indexOf('?');
        if (q >= 0) {
            query = pathPart.substring(q);
            pathPart = pathPart.substring(0, q);
        }
        pathPart = cleanPath(pathPart);
        String prefix = apiPrefix == null || apiPrefix.trim().isEmpty() ? "/api" : cleanPath(apiPrefix.trim());

        Set<String> candidates = new LinkedHashSet<>();
        candidates.add(pathPart);
        boolean hasApiPrefix = pathPart.equals(prefix) || pathPart.startsWith(prefix + "/");
        if (!hasApiPrefix) {
            candidates.add(joinPath(prefix, pathPart));
            if (!pathPart.startsWith(PLUGINS_SEGMENT) && pluginName != null && !pluginName.trim().isEmpty()) {
                candidates.add(joinPath(prefix + PLUGINS_SEGMENT + pluginName.trim(), pathPart));
            }
        }

        for (String candidate : candidates) {
            for (ApiInfo info : endpoints) {
                if (info == null || info.getPath() == null) {
                    continue;
                }
                String infoMethod = info.getHttpMethod() == null ? "" : info.getHttpMethod().trim();
                if (!infoMethod.equalsIgnoreCase(m) && !"*".equals(infoMethod) && !"ANY".equalsIgnoreCase(infoMethod)) {
                    continue;
                }
                if (pathTemplateMatches(info.getPath(), candidate)) {
                    // 返回具体候选路径而非带 {xxx} 的模板路径，否则 callLocalApi 会把 {pageId} 当字面参数值
                    return new LocalRoute(true, candidate + query);
                }
            }
        }
        return new LocalRoute(false, "");
    }

    private static String cleanPath(String p) {
        String s = p == null || p.trim().isEmpty() ? "/" : p.trim().replace('\\', '/');
        while (!s.startsWith("/")) {
            s = "/" + s;
        }
        while (s.length() > 1 && s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private static String joinPath(String base, String child) {
        String b = cleanPath(base);
        String c = cleanPath(child);
        if ("/".equals(c)) {
            return b;
        }
        return "/".equals(b) ? c : b + c;
    }

    private static boolean pathTemplateMatches(String template, String concrete) {
        String[] tSegs = cleanPath(template).substring(1).split("/", -1);
        String[] cSegs = cleanPath(concrete).substring(1).split("/", -1);
        if (tSegs.length == 1 && tSegs[0].isEmpty() && cSegs.length == 1 && cSegs[0].isEmpty()) {
            return true;
        }
        if (tSegs.length != cSegs.length) {
            return false;
        }
        for (int i = 0; i < tSegs.length; i++) {
            String ts = tSegs[i];
            if (ts.startsWith("{") && ts.endsWith("}") && ts.length() > 2) {
                if (cSegs[i] == null || cSegs[i].isEmpty()) {
                    return false;
                }
            } else if (!ts.equals(cSegs[i])) {
                return false;
            }
        }
        return true;
    }

    /** 内层返回转换：AjaxResult 原样返回（保留真实 code/msg/data）；null 给明确错误；其它对象包进 data。 */
    static AjaxResult convertInternalResult(Object result) {
        if (result instanceof AjaxResult) {
            return (AjaxResult) result;
        }
        if (result == null) {
            return AjaxResult.error(t("custompanel.action.internal-empty-result",
                    "内部接口无返回结果（可能路由不存在或方法不匹配）"));
        }
        return AjaxResult.success(t("custompanel.action.executed", "动作已执行"), result);
    }

    private static String abbreviate(String s, int max) {
        if (s == null) {
            return "";
        }
        String t = s.trim();
        return t.length() <= max ? t : t.substring(0, max) + "...";
    }

    private String pluginName() {
        return plugin == null || plugin.getName() == null || plugin.getName().isEmpty()
                ? "CustomPanel" : plugin.getName();
    }

    private List<ApiInfo> registeredApis() {
        try {
            HttpOverMcPlugin soys = HttpOverMcPlugin.getInstance();
            if (soys == null || soys.getApi() == null || soys.getApi().getApiRegistration() == null) {
                return new ArrayList<>();
            }
            List<ApiInfo> apis = soys.getApi().getApiRegistration().getRegisteredApis();
            return apis == null ? new ArrayList<ApiInfo>() : apis;
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    /** SOYS 出站 HTTP 客户端（主插件未就绪时返回 null，调用方按空处理）。 */
    private HttpClientApi httpClient() {
        if (HttpOverMcPlugin.getInstance() == null) {
            return null;
        }
        com.github.cocosoys.mc.soyshttpovermc.api.SoysHttpOverMcApi api = HttpOverMcPlugin.getInstance().getApi();
        return api == null ? null : api.getHttpClient();
    }

    /** 字面量环回 host 快速拦截（同时覆盖空 host / 非法 URI 失败关闭）。 */
    static boolean isLiteralLoopback(String url) {
        try {
            URI uri = new URI(url);
            String host = uri.getHost();
            if (host == null || host.isEmpty()) {
                return true;
            }
            String h = host.toLowerCase();
            return "localhost".equals(h) || "127.0.0.1".equals(h)
                    || "0.0.0.0".equals(h) || "::1".equals(h) || "[::1]".equals(h);
        } catch (Exception e) {
            return true;
        }
    }

    /** DNS 解析级 SSRF 防护：遍历域名解析出的全部 IP，任一落在环回/任意本地/链路本地/私网段即拒绝；解析失败拒绝。 */
    static boolean isPrivateResolvedHost(String url) {
        try {
            URI uri = new URI(url);
            String host = uri.getHost();
            if (host == null || host.isEmpty()) {
                return true;
            }
            InetAddress[] addresses = InetAddress.getAllByName(host);
            if (addresses == null || addresses.length == 0) {
                return true;
            }
            for (InetAddress addr : addresses) {
                if (isBlockedAddress(addr)) {
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            return true; // 解析失败一律拒绝（fail-closed）
        }
    }

    /** 私网/环回地址纯判定（使用 JDK 标准段判定，不再把公网 192.* / 169.* 误杀）。 */
    static boolean isBlockedAddress(InetAddress addr) {
        if (addr == null) {
            return true;
        }
        if (addr.isAnyLocalAddress() || addr.isLoopbackAddress()
                || addr.isLinkLocalAddress() || addr.isSiteLocalAddress()) {
            return true;
        }
        byte[] b = addr.getAddress();
        // IPv6 ULA fc00::/7（JDK isSiteLocalAddress 仅覆盖 fec0::/10）
        return b != null && b.length == 16 && (b[0] & 0xFE) == 0xFC;
    }

    // ===== 内部 =====

    /**
     * 动作级权限判定：{@code permission} 为空表示不额外校验动作级权限（直接放行，端点自身权限仍生效）；非空则经主插件组合权限服务
     * 判定当前凭证（会话令牌 / X-API-Key）是否持有该节点。节点按 SOYS 约定归一（{@code ':' ≡ '.'}），
     * 支持全量 {@code *} 与段级尾通配。
     *
     * @param a          动作定义
     * @param credential 请求凭证
     * @return true=有权限；false=无权限；null=主插件权限服务不可用（调用方按失败关闭处理）
     */
    private static Boolean actionPermissionGranted(PanelAction a, CredentialPresentation credential) {
        HttpOverMcPlugin soys = HttpOverMcPlugin.getInstance();
        Function<String, Boolean> checker = null;
        if (soys != null && soys.getCombinedPermissionService() != null) {
            checker = node -> soys.getCombinedPermissionService().hasPermission(credential, node);
        }
        return actionPermissionGranted(a.getPermission(), checker);
    }

    /**
     * 纯判定入口（便于无 Spigot 运行时的单元测试）：权限为空不额外限制（放行）；
     * checker 为空表示权限服务不可用；checker 抛异常同样按不可用处理（调用方失败关闭）。
     *
     * @param permission 动作级权限节点，可空
     * @param checker    节点 → 是否持有的判定函数，可空
     * @return true=放行；false=拒绝；null=权限服务不可用
     */
    static Boolean actionPermissionGranted(String permission, Function<String, Boolean> checker) {
        String node = permission == null ? "" : permission.trim();
        if (node.isEmpty()) {
            return Boolean.TRUE;
        }
        if (checker == null) {
            return null;
        }
        try {
            return checker.apply(node.replace(':', '.'));
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** 同页动作键查重（忽略大小写）；excludeActionId 非空时排除该动作（修改场景排除自身），命中返回记录。 */
    private PanelAction findByKey(Long pageId, String key, Long excludeActionId) {
        for (PanelAction a : DATA.select(PanelAction.class)) {
            if (pageId != null && pageId.equals(a.getPageId())
                    && a.getActionKey() != null && a.getActionKey().equalsIgnoreCase(key)
                    && (excludeActionId == null || !excludeActionId.equals(a.getActionId()))) {
                return a;
            }
        }
        return null;
    }

    /** 实体 → 展示 VO。 */
    private ActionDefVO toVO(PanelAction a) {
        ActionDefVO vo = new ActionDefVO();
        vo.setActionId(a.getActionId());
        vo.setPageId(a.getPageId());
        vo.setActionKey(a.getActionKey());
        vo.setActionName(a.getActionName());
        vo.setActionType(a.getActionType());
        vo.setActionTarget(a.getActionTarget());
        vo.setConfirm(a.getConfirm());
        vo.setPermission(a.getPermission());
        vo.setSortOrder(a.getSortOrder());
        vo.setRemark(a.getRemark());
        vo.setCreateTime(a.getCreateTime());
        vo.setUpdateTime(a.getUpdateTime());
        return vo;
    }

    private static boolean contains(String source, String keyword) {
        if (keyword == null || keyword.isEmpty()) {
            return true;
        }
        return source != null && source.toLowerCase().contains(keyword.toLowerCase());
    }

    private static Long parseId(String id) {
        try {
            return Long.valueOf(id.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
