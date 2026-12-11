package cn.com.vastbase.vastcortex.llm.support;

/**
 * 写回密钥时区分「未改 / 掩码」与「新密钥」。列表里的 {@code ****} 不得当新密钥入库。
 */
public final class SecretWriteGuard {

    public static final String PROVIDER_MASK = "****";
    public static final String MODEL_MASK = "********";

    private SecretWriteGuard() {
    }

    public static boolean shouldKeepExisting(String incoming) {
        if (incoming == null) {
            return true;
        }
        String trimmed = incoming.trim();
        if (trimmed.isEmpty()) {
            return true;
        }
        return PROVIDER_MASK.equals(trimmed) || MODEL_MASK.equals(trimmed);
    }

    public static String normalizeIncoming(String incoming) {
        if (shouldKeepExisting(incoming)) {
            return null;
        }
        return incoming.trim();
    }
}
