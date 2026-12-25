package com.github.cocosoys.mc.custompanel.config;

/**
 * CustomPanel 配置键与默认值唯一真源（硬编码治理 B4）。
 *
 * <p>所有业务代码读取 {@code config.yml} 时一律引用本类的 KEY_* 与 DEFAULT_* 常量，
 * 不再在各 Service 内重复书写字符串键名与数字默认值；值仍由 config.yml 下发。</p>
 */
public final class PanelConfig {

    /** 是否注册内置演示托管实体（demo-item）。 */
    public static final String KEY_DEMO_ENTITY_ENABLED = "demo-entity.enabled";
    public static final boolean DEFAULT_DEMO_ENTITY_ENABLED = true;

    /** 单页布局最大控件数。 */
    public static final String KEY_MAX_FIELDS = "designer.max-fields";
    public static final int DEFAULT_MAX_FIELDS = 200;

    /** 布局 fieldsJson 最大字节数（256 KiB）。 */
    public static final String KEY_MAX_CONF_BYTES = "designer.max-conf-bytes";
    public static final int DEFAULT_MAX_CONF_BYTES = 262144;

    /** 内联命令模板最大字节数（4 KiB）。 */
    public static final String KEY_MAX_INLINE_TARGET_BYTES = "designer.max-inline-target-bytes";
    public static final int DEFAULT_MAX_INLINE_TARGET_BYTES = 4096;

    private PanelConfig() {
    }
}
