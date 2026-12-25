package com.github.cocosoys.mc.custompanel.spring.service;

import com.github.cocosoys.mc.custompanel.spring.entity.PanelLayout;
import com.github.cocosoys.mc.custompanel.spring.entity.vo.PanelLayoutSaveRequest;
import com.github.cocosoys.mc.soyshttpovermc.util.AjaxResult;
import com.github.cocosoys.mc.soyshttpovermc.web.gateway.policy.auth.issuer.CredentialPresentation;

/**
 * 页面设计器布局服务契约：confJson 单源的 CRUD、发布与旧数据迁移。
 */
public interface IPanelLayoutService {

    /** 按页面取当前生效布局（含一次性迁移），返回 LayoutVO。 */
    AjaxResult detail(Long pageId);

    /** 设计器读取当前编辑目标布局：返回版本号最大的记录（不限 DRAFT/PUBLISHED），无则 data=null。 */
    AjaxResult designerDetail(Long pageId);

    /**
     * 设计器上限与枚举选项（config.yml designer.max-* 的运行时值 + B3 单源枚举）。
     *
     * <p>设计器前端需要知道「控件数上限」「布局字节上限」以及触发时机/内联类型下拉选项，
     * 不在前端硬编码拷贝；前端只做展示与预校验，判定权仍在服务端。</p>
     *
     * @return {maxFields, maxConfBytes, maxInlineTargetBytes, triggers, inlineTypes}
     */
    AjaxResult limits();

    /** 保存草稿（每次保存追加一个新 DRAFT 版本，版本递增）；返回 LayoutVO，字段数 / 大小按 config.yml 上限校验。 */
    AjaxResult save(PanelLayoutSaveRequest request, CredentialPresentation credential);

    /** 发布指定页面当前布局：旧版本置 DRAFT，最新版置 PUBLISHED。 */
    AjaxResult publish(Long pageId, CredentialPresentation credential);

    /** 直接以当前提交内容发布一个新 PUBLISHED 版本（其余 PUBLISHED 版本置 DRAFT），返回新 LayoutVO。 */
    AjaxResult publishCurrent(PanelLayoutSaveRequest request, CredentialPresentation credential);

    /** 按 layoutId 删除布局。 */
    AjaxResult remove(Long layoutId);

    /** 取页面当前 PUBLISHED 布局（不触发迁移），供 schema 聚合使用；无则 null。 */
    PanelLayout latestPublished(Long pageId);

    /** 旧数据幂等迁移：panel_field 有数据且本页无布局时生成 v1 PUBLISHED 布局。 */
    void ensureMigrated(Long pageId);

    /** 级联删除：清掉页面下全部布局版本，返回删除条数。 */
    int removeByPageId(Long pageId);
}
