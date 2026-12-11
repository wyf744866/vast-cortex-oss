package cn.com.vastbase.vastcortex.llm.gateway.proxy;

import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * HTTP 对话网关 failover 冷却（仅 {@code ModelGatewayProxy} 使用）。
 * 按 {@link ModelConfig#getId()} 记录截止时间；不进入 {@code SystemModelService.gatewayChain()}。
 * <p>
 * 另有包内测试构造器时，Spring 仍会看到「多构造器」；注入构造器必须标 {@link Autowired}，
 * 否则会退回无参实例化并报 No default constructor（与 {@code LlmCryptoService} 同因）。
 */
@Component
public class GatewayFailoverCooldown {

    private static final int INITIAL_CAPACITY = 16;

    private final Duration cooldown;
    private final Clock clock;
    private final ConcurrentHashMap<String, Instant> coolingUntil = new ConcurrentHashMap<>(INITIAL_CAPACITY);

    @Autowired
    public GatewayFailoverCooldown(LlmProperties llmProperties) {
        this(llmProperties.getGatewayFailoverCooldown(), Clock.systemUTC());
    }

    GatewayFailoverCooldown(Duration cooldown, Clock clock) {
        this.cooldown = cooldown == null ? Duration.ZERO : cooldown;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    /**
     * 取得链之后、遍历之前调用：跳过仍在冷却的节点。
     * 若全部在冷却（或冷却关闭），返回原顺序，调用方仍试一轮。
     */
    public List<ModelConfig> preferAvailable(List<ModelConfig> chain) {
        if (chain == null || chain.isEmpty() || !enabled()) {
            return chain;
        }
        List<ModelConfig> available = new ArrayList<>(chain.size());
        for (ModelConfig config : chain) {
            if (config == null) {
                continue;
            }
            if (!isCooling(config.getId())) {
                available.add(config);
            }
        }
        if (available.isEmpty()) {
            return chain;
        }
        if (available.size() == chain.size()) {
            return chain;
        }
        return available;
    }

    public void mark(String modelId) {
        if (!enabled() || modelId == null || modelId.isBlank()) {
            return;
        }
        coolingUntil.put(modelId, clock.instant().plus(cooldown));
    }

    private boolean isCooling(String modelId) {
        if (!enabled() || modelId == null || modelId.isBlank()) {
            return false;
        }
        Instant expiry = coolingUntil.get(modelId);
        if (expiry == null) {
            return false;
        }
        if (!clock.instant().isBefore(expiry)) {
            coolingUntil.remove(modelId, expiry);
            return false;
        }
        return true;
    }

    private boolean enabled() {
        return !cooldown.isZero() && !cooldown.isNegative();
    }
}
