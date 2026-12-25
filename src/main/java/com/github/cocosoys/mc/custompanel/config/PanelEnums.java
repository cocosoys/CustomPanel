package com.github.cocosoys.mc.custompanel.config;

import com.github.cocosoys.mc.custompanel.spring.entity.PanelAction;
import com.github.cocosoys.mc.custompanel.spring.entity.PanelEvent;
import com.github.cocosoys.mc.custompanel.spring.entity.PanelPage;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 枚举下拉选项单源（硬编码治理 B3）：取值全部来自各实体常量类的 {@code values()}，
 * 标签集中在此处维护；前端只消费后端下发的 {@code {value, label}} 列表，不再各自硬编码枚举白名单。
 *
 * <p>各接口按所在页面已有权限下发（见对应 Controller），避免跨菜单权限 403。</p>
 */
public final class PanelEnums {

    private PanelEnums() {
    }

    /** 触发时机选项：[{value, label}]（用于设计器事件下拉与 limits 下发）。 */
    public static List<Map<String, Object>> triggerOptions() {
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put(PanelEvent.Trigger.ON_LOAD, "页面加载");
        labels.put(PanelEvent.Trigger.ON_CHANGE, "值变化");
        labels.put(PanelEvent.Trigger.ON_CLICK, "点击");
        labels.put(PanelEvent.Trigger.BEFORE_SUBMIT, "提交前");
        labels.put(PanelEvent.Trigger.AFTER_SUBMIT, "提交后");
        return optionsFromValues(PanelEvent.Trigger.values(), labels);
    }

    /** 内联命令类型选项：[{value, label}]（仅 HTTP / INTERNAL，COMMAND 必须绑定动作）。 */
    public static List<Map<String, Object>> inlineTypeOptions() {
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put(PanelEvent.InlineType.HTTP, "HTTP 请求");
        labels.put(PanelEvent.InlineType.INTERNAL, "内部接口调用");
        return optionsFromValues(PanelEvent.InlineType.values(), labels);
    }

    /** 动作类型选项：[{value, label}]（COMMAND / HTTP / INTERNAL）。 */
    public static List<Map<String, Object>> actionTypeOptions() {
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put(PanelAction.ActionType.COMMAND, "后台命令");
        labels.put(PanelAction.ActionType.HTTP, "HTTP 回调");
        labels.put(PanelAction.ActionType.INTERNAL, "内部接口");
        return optionsFromValues(PanelAction.ActionType.values(), labels);
    }

    /**
     * 存储模式选项：[{value, label, desc, needEntity}]。
     * {@code needEntity} 供页面表单决定是否需要选择绑定实体，前端无需硬编码 MANAGED 字面量判断。
     */
    public static List<Map<String, Object>> storeModeOptions() {
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put(PanelPage.StoreMode.FREE, "自由模式");
        labels.put(PanelPage.StoreMode.MANAGED, "托管模式");
        Map<String, String> descs = new LinkedHashMap<>();
        descs.put(PanelPage.StoreMode.FREE, "通用行存储");
        descs.put(PanelPage.StoreMode.MANAGED, "绑定实体");

        List<Map<String, Object>> out = new ArrayList<>();
        for (String value : PanelPage.StoreMode.values()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("value", value);
            item.put("label", labels.getOrDefault(value, value));
            item.put("desc", descs.getOrDefault(value, ""));
            item.put("needEntity", PanelPage.StoreMode.MANAGED.equals(value));
            out.add(item);
        }
        return out;
    }

    private static List<Map<String, Object>> optionsFromValues(List<String> values,
                                                               Map<String, String> labels) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (String value : values) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("value", value);
            item.put("label", labels.getOrDefault(value, value));
            out.add(item);
        }
        return out;
    }
}
