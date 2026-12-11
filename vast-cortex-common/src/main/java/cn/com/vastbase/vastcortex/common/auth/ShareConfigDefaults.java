package cn.com.vastbase.vastcortex.common.auth;

/**
 * share_config 默认 JSON（global 占位）。与 Flyway V8 种子及 platform {@code ShareConfig.defaultGlobal()} 对齐。
 */
public final class ShareConfigDefaults {

    public static final String GLOBAL_JSON =
            "{\"version\":2,\"read_scope\":{\"access_level\":\"global\",\"department_ids\":[],\"user_ids\":[]}}";

    private ShareConfigDefaults() {
    }
}
