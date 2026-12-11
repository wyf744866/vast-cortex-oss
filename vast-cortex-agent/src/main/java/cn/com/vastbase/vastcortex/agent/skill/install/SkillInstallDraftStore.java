package cn.com.vastbase.vastcortex.agent.skill.install;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agentscope.core.skill.AgentSkill;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 安装草稿：进程本地目录 + TTL。create 时顺带清扫过期目录。
 */
@Component
public class SkillInstallDraftStore {

    public static final long DEFAULT_TTL_SECONDS = 60L * 60L;
    public static final String DRAFTS_DIR_NAME = "_skill_install_drafts";

    private static final Logger log = LoggerFactory.getLogger(SkillInstallDraftStore.class);

    private final Path draftsRoot;
    private final ObjectMapper objectMapper;
    private final SkillPackageLoader packageLoader;
    private final long ttlSeconds;

    /** Spring 注入入口；包内四参构造给单测指定草稿根与 TTL。 */
    @Autowired
    public SkillInstallDraftStore(
            AgentProperties properties,
            ObjectMapper objectMapper,
            SkillPackageLoader packageLoader) {
        this(properties.workspacePath().resolve(DRAFTS_DIR_NAME), objectMapper, packageLoader, DEFAULT_TTL_SECONDS);
    }

    SkillInstallDraftStore(
            Path draftsRoot,
            ObjectMapper objectMapper,
            SkillPackageLoader packageLoader,
            long ttlSeconds) {
        this.draftsRoot = draftsRoot;
        this.objectMapper = objectMapper;
        this.packageLoader = packageLoader;
        this.ttlSeconds = ttlSeconds;
    }

    public DraftRecord create(String operatorId, AgentSkill skill) {
        if (operatorId == null || operatorId.isBlank()) {
            throw new VastCortexBadRequestException("operator is required");
        }
        sweepExpired();
        String draftId = UUID.randomUUID().toString().replace("-", "");
        long expiresAt = Instant.now().getEpochSecond() + ttlSeconds;
        Path dir = draftsRoot.resolve(draftId);
        try {
            Files.createDirectories(dir);
            DraftPayload payload = new DraftPayload();
            payload.operatorId = operatorId;
            payload.expiresAtEpochSec = expiresAt;
            payload.source = skill.getSource();
            payload.skillMd = SkillPackageLoader.toSkillMarkdown(skill);
            payload.resources = skill.getResources() == null
                    ? Map.of()
                    : new LinkedHashMap<>(skill.getResources());
            objectMapper.writerWithDefaultPrettyPrinter()
                    .writeValue(dir.resolve("draft.json").toFile(), payload);
        } catch (IOException e) {
            throw new IllegalStateException("failed to persist skill install draft", e);
        }
        return new DraftRecord(draftId, expiresAt, skill);
    }

    public DraftRecord requireOwned(String draftId, String operatorId) {
        DraftPayload payload = readPayload(draftId);
        if (payload.expiresAtEpochSec < Instant.now().getEpochSecond()) {
            discardQuietly(draftId);
            throw new VastCortexNotFoundException("skill install draft expired: " + draftId);
        }
        if (operatorId == null || !operatorId.equals(payload.operatorId)) {
            throw new VastCortexNotFoundException("skill install draft not found: " + draftId);
        }
        AgentSkill skill = packageLoader.loadDraft(payload.skillMd, payload.resources, payload.source);
        return new DraftRecord(draftId, payload.expiresAtEpochSec, skill);
    }

    public void discard(String draftId, String operatorId) {
        DraftPayload payload = readPayload(draftId);
        if (operatorId == null || !operatorId.equals(payload.operatorId)) {
            throw new VastCortexNotFoundException("skill install draft not found: " + draftId);
        }
        discardQuietly(draftId);
    }

    void sweepExpired() {
        if (!Files.isDirectory(draftsRoot)) {
            return;
        }
        long now = Instant.now().getEpochSecond();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(draftsRoot)) {
            for (Path dir : stream) {
                if (!Files.isDirectory(dir)) {
                    continue;
                }
                Path file = dir.resolve("draft.json");
                if (!Files.isRegularFile(file)) {
                    continue;
                }
                try {
                    DraftPayload payload = objectMapper.readValue(file.toFile(), DraftPayload.class);
                    if (payload.expiresAtEpochSec < now) {
                        discardQuietly(dir.getFileName().toString());
                    }
                } catch (IOException e) {
                    log.warn("failed to inspect skill install draft {}", dir, e);
                }
            }
        } catch (IOException e) {
            log.warn("failed to sweep skill install drafts under {}", draftsRoot, e);
        }
    }

    private DraftPayload readPayload(String draftId) {
        if (draftId == null || draftId.isBlank()) {
            throw new VastCortexBadRequestException("draftId is required");
        }
        Path file = draftsRoot.resolve(draftId).resolve("draft.json");
        if (!Files.isRegularFile(file)) {
            throw new VastCortexNotFoundException("skill install draft not found: " + draftId);
        }
        try {
            return objectMapper.readValue(file.toFile(), DraftPayload.class);
        } catch (IOException e) {
            throw new IllegalStateException("failed to read skill install draft", e);
        }
    }

    private void discardQuietly(String draftId) {
        Path dir = draftsRoot.resolve(draftId);
        if (!Files.isDirectory(dir)) {
            return;
        }
        try {
            try (var walk = Files.walk(dir)) {
                walk.sorted((a, b) -> b.compareTo(a)).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException e) {
                        log.warn("failed to delete draft path {}", path, e);
                    }
                });
            }
        } catch (IOException e) {
            log.warn("failed to discard draft {}", draftId, e);
        }
    }

    public record DraftRecord(String draftId, long expiresAtEpochSec, AgentSkill skill) {
    }

    public static final class DraftPayload {
        public String operatorId;
        public long expiresAtEpochSec;
        public String source;
        public String skillMd;
        public Map<String, String> resources;
    }
}
