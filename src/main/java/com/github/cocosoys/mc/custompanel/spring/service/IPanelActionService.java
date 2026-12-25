package com.github.cocosoys.mc.custompanel.spring.service;

import com.github.cocosoys.mc.custompanel.spring.entity.PanelAction;
import com.github.cocosoys.mc.custompanel.spring.entity.vo.ActionDefVO;
import com.github.cocosoys.mc.custompanel.spring.entity.vo.ActionExecuteRequest;
import com.github.cocosoys.mc.custompanel.spring.entity.vo.InlineExecuteRequest;
import com.github.cocosoys.mc.soyshttpovermc.util.AjaxResult;
import com.github.cocosoys.mc.soyshttpovermc.util.TableDataInfo;
import com.github.cocosoys.mc.soyshttpovermc.web.gateway.policy.auth.issuer.CredentialPresentation;

import java.util.List;

/**
 * 动作定义管理服务（抽象契约）：动作元数据的 CRUD、按页面级联清理与执行分派。
 *
 * <p>实现见 {@link com.github.cocosoys.mc.custompanel.spring.impl.PanelActionServiceImpl}。</p>
 */
public interface IPanelActionService {

    /**
     * 动作类型下拉选项（单源来自 {@code PanelAction.ActionType.values()}，供页面下拉/标签/默认值消费）。
     */
    AjaxResult types();

    /**
     * 动作列表（分页 + 条件过滤）。
     *
     * @param pageNum    页码（从 1 起，可空）
     * @param pageSize   每页条数（可空）
     * @param pageId     所属页面 ID 精确过滤（可空）
     * @param actionKey  动作键模糊匹配（可空）
     * @param actionName 动作名称模糊匹配（可空）
     * @return 若依分页体 {code,msg,rows,total}
     */
    TableDataInfo list(Integer pageNum, Integer pageSize, Long pageId, String actionKey, String actionName);

    /**
     * 动作详情。
     */
    AjaxResult detail(Long actionId);

    /**
     * 新增动作（所属页面必须存在）。
     */
    AjaxResult add(PanelAction action, CredentialPresentation credential);

    /**
     * 修改动作（非空才覆盖）。
     */
    AjaxResult update(Long actionId, PanelAction action, CredentialPresentation credential);

    /**
     * 批量删除动作（逗号分隔 ID）：若任一待删动作仍被事件引用则整体拒绝（不产生悬空事件）。
     */
    AjaxResult remove(String actionIds, CredentialPresentation credential);

    /**
     * 按页面级联清理：删除某页面下的全部动作定义（供页面删除时调用）。
     *
     * @param pageId 页面 ID
     * @return 实际删除条数
     */
    int removeByPageId(Long pageId);

    /**
     * 按页面全量取动作展示对象（供页面定义聚合 Schema 使用，按排序规则有序）。
     *
     * @param pageId 页面 ID（非空）
     * @return 该页面下全部动作的展示对象列表
     */
    List<ActionDefVO> listByPageId(Long pageId);

    /**
     * 执行动作（按 {@code actionType} 分派：COMMAND 主线程命令 / HTTP 出站请求 / INTERNAL 本地分发）。
     *
     * <p>三类动作均为同步执行并返回真实结果：COMMAND 在主线程（或经调度切回主线程等待返回）派发控制台命令；
     * HTTP 复用 SOYS {@code HttpClientApi} 出站请求（非 GET/HEAD 以 JSON 发送上下文，不透传调用者凭证）；
     * INTERNAL 本地分发到已注册接口并透传调用者凭证。</p>
     *
     * <p>插值上下文：请求参数（params）优先，记录上下文（recordId 对应 dataJson）同名不覆盖；
     * {@code operator}/{@code player}（取当前登录玩家）、{@code pageId}、{@code recordId} 由服务端权威覆盖，不可伪造。</p>
     *
     * <p>动作级权限：{@code panel_action.permission} 非空时，执行前先校验调用方凭证是否持有该节点
     * （{@code ':' ≡ '.'} 归一），无权限返回 403；为空则不额外校验动作级权限（仅依赖端点权限
     * {@code custompanel-erp:action:execute} 与动作自身引擎约束）。</p>
     *
     * @param actionId   动作 ID
     * @param request    执行上下文（可空；recordId + params）
     * @param credential 调用方凭证
     * @return AjaxResult（真实执行结果 / 权限、参数或安全校验失败原因）
     */
    AjaxResult execute(Long actionId, ActionExecuteRequest request, CredentialPresentation credential);

    /**
     * 执行设计器内联命令（{@code POST /panel/action/execute-inline}）。
     *
     * <p>仅接受 HTTP / INTERNAL，COMMAND 直接拒绝——命令必须绑定已有 action。
     * 不落库，复用与 {@link #execute} 相同的同步执行引擎（插值 / SSRF / 审计）；端点权限由
     * {@code custompanel-erp:action:execute} 声明，内联模板长度由
     * {@code designer.max-inline-target-bytes} 约束。</p>
     *
     * @param request    内联请求（type / target / params / pageId / recordId）
     * @param credential 调用方凭证
     * @return AjaxResult（真实执行结果 / 参数或安全校验失败原因）
     */
    AjaxResult executeInline(InlineExecuteRequest request, CredentialPresentation credential);
}
