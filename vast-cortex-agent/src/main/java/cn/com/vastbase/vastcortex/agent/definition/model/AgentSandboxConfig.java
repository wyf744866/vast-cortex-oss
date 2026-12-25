package cn.com.vastbase.vastcortex.agent.definition.model;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonPOJOBuilder;

import java.util.Locale;
import java.util.Objects;

/**
 * 编排 Agent 沙盒配置；省略或 JSON {@code null} 时按 {@code LOCAL} / 空镜像 / {@code USER} 补齐。
 */
@JsonDeserialize(builder = AgentSandboxConfig.Builder.class)
public final class AgentSandboxConfig {

    public static final String MODE_LOCAL = "LOCAL";
    public static final String MODE_DOCKER = "DOCKER";
    public static final String ISOLATION_USER = "USER";
    public static final String ISOLATION_SESSION = "SESSION";

    private final String mode;
    private final String image;
    private final String isolationScope;

    private AgentSandboxConfig(String mode, String image, String isolationScope) {
        this.mode = mode;
        this.image = image;
        this.isolationScope = isolationScope;
    }

    public static AgentSandboxConfig defaults() {
        return Holder.DEFAULTS;
    }

    private static final class Holder {
        private static final AgentSandboxConfig DEFAULTS = create(null, null, null);
    }

    public static AgentSandboxConfig of(String mode, String image, String isolationScope) {
        return create(mode, image, isolationScope);
    }

    @JsonProperty("mode")
    public String mode() {
        return mode;
    }

    @JsonProperty("image")
    public String image() {
        return image;
    }

    @JsonProperty("isolationScope")
    public String isolationScope() {
        return isolationScope;
    }

    public boolean dockerMode() {
        return MODE_DOCKER.equals(mode);
    }

    public boolean sessionIsolation() {
        return ISOLATION_SESSION.equals(isolationScope);
    }

    /** {@code DOCKER} 且 image 留空时使用站点 default-image。 */
    public String resolvedImage(String defaultImage) {
        if (!image.isEmpty()) {
            return image;
        }
        if (defaultImage == null) {
            return "";
        }
        return defaultImage.trim();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof AgentSandboxConfig that)) {
            return false;
        }
        return mode.equals(that.mode)
                && image.equals(that.image)
                && isolationScope.equals(that.isolationScope);
    }

    @Override
    public int hashCode() {
        return Objects.hash(mode, image, isolationScope);
    }

    private static AgentSandboxConfig create(String mode, String image, String isolationScope) {
        String resolvedMode = normalizeMode(mode);
        String resolvedImage = image == null ? "" : image.trim();
        String resolvedIsolation = normalizeIsolation(isolationScope);
        return new AgentSandboxConfig(resolvedMode, resolvedImage, resolvedIsolation);
    }

    private static String normalizeMode(String mode) {
        if (mode == null || mode.isBlank()) {
            return MODE_LOCAL;
        }
        String trimmed = mode.trim().toUpperCase(Locale.ROOT);
        if (MODE_LOCAL.equals(trimmed) || MODE_DOCKER.equals(trimmed)) {
            return trimmed;
        }
        throw new VastCortexBadRequestException("sandbox.mode must be LOCAL or DOCKER");
    }

    private static String normalizeIsolation(String isolationScope) {
        if (isolationScope == null || isolationScope.isBlank()) {
            return ISOLATION_USER;
        }
        String trimmed = isolationScope.trim().toUpperCase(Locale.ROOT);
        if (ISOLATION_USER.equals(trimmed) || ISOLATION_SESSION.equals(trimmed)) {
            return trimmed;
        }
        throw new VastCortexBadRequestException("sandbox.isolationScope must be USER or SESSION");
    }

    @JsonPOJOBuilder(withPrefix = "")
    public static final class Builder {

        private String mode;
        private String image;
        private String isolationScope;

        public Builder mode(String mode) {
            this.mode = mode;
            return this;
        }

        public Builder image(String image) {
            this.image = image;
            return this;
        }

        public Builder isolationScope(String isolationScope) {
            this.isolationScope = isolationScope;
            return this;
        }

        @JsonAnySetter
        public void unknown(String field, Object ignored) {
            throw new VastCortexBadRequestException("unknown sandbox field: " + field);
        }

        public AgentSandboxConfig build() {
            return create(mode, image, isolationScope);
        }
    }
}
