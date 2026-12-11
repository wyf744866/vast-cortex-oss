package cn.com.vastbase.vastcortex.agent.skill.install;

import cn.com.vastbase.vastcortex.agent.skill.catalog.SkillMetadata;
import cn.com.vastbase.vastcortex.agent.tool.SkillBoundToolRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import io.agentscope.core.skill.AgentSkill;
import io.agentscope.core.skill.util.MarkdownSkillParser;
import io.agentscope.core.skill.util.SkillUtil;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 上传字节 / 已组装 SKILL.md → {@link AgentSkill}。
 * ZIP 自行预扫描（条目数 / 展开上限 / 恰好一个 SKILL.md），支持根上 SKILL.md 与目录套一层。
 * macOS 打包噪声（{@code __MACOSX/}、{@code .DS_Store}）在计入上限前丢弃。
 * 资源列是 PG text：非 UTF-8 / 含 NUL 的二进制（gif/png 等）跳过，避免 confirm 落库 500。
 */
@Component
public class SkillPackageLoader {

    /** 与 spring.servlet.multipart.max-file-size 保持一致。 */
    public static final long MAX_UPLOAD_BYTES = 10L * 1024L * 1024L;
    public static final int MAX_ZIP_ENTRIES = 2000;
    public static final long MAX_UNCOMPRESSED_BYTES = 50L * 1024L * 1024L;
    public static final String SOURCE_UPLOAD = "upload";
    public static final String SOURCE_COMPOSE = "compose";
    private static final String SKILL_MD = "SKILL.md";

    private final SkillBoundToolRegistry boundTools;
    private final ObjectProvider<CorpusRegistry> corpusRegistry;

    public SkillPackageLoader(
            SkillBoundToolRegistry boundTools,
            ObjectProvider<CorpusRegistry> corpusRegistry) {
        this.boundTools = boundTools;
        this.corpusRegistry = corpusRegistry;
    }

    public AgentSkill loadUpload(String filename, byte[] bytes) {
        requireUploadBytes(filename, bytes);
        String lower = filename.toLowerCase(Locale.ROOT);
        AgentSkill raw;
        try {
            if (lower.endsWith(".zip")) {
                ExtractedZip extracted = extractZip(bytes);
                raw = SkillUtil.createFrom(extracted.skillMd(), extracted.resources(), SOURCE_UPLOAD);
            } else if (lower.endsWith(".md")) {
                // 任意 .md：按 SKILL.md 正文解析（文件名常被改成 skill 名.md）
                String md = new String(bytes, StandardCharsets.UTF_8);
                raw = SkillUtil.createFrom(md, Map.of(), SOURCE_UPLOAD);
            } else {
                throw new IllegalArgumentException("only .zip or .md is supported");
            }
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof IllegalArgumentException iae) {
                throw iae;
            }
            throw new IllegalArgumentException("failed to parse skill package: " + ex.getMessage(), ex);
        }
        return finalizeSkill(raw);
    }

    public AgentSkill loadComposedMarkdown(String skillMd) {
        if (skillMd == null || skillMd.isBlank()) {
            throw new IllegalArgumentException("SKILL.md content is required");
        }
        AgentSkill raw = SkillUtil.createFrom(skillMd, Map.of(), SOURCE_COMPOSE);
        return finalizeSkill(raw);
    }

    /** 草稿回读：走同一 finalize 校验内核。 */
    public AgentSkill loadDraft(String skillMd, Map<String, String> resources, String source) {
        if (skillMd == null || skillMd.isBlank()) {
            throw new IllegalArgumentException("SKILL.md content is required");
        }
        String resolvedSource = source == null || source.isBlank() ? SOURCE_UPLOAD : source;
        Map<String, String> res = resources == null ? Map.of() : resources;
        AgentSkill raw = SkillUtil.createFrom(skillMd, res, resolvedSource);
        return finalizeSkill(raw);
    }

    /** 草稿落库前再校验一遍。 */
    public AgentSkill revalidate(AgentSkill raw) {
        return finalizeSkill(raw);
    }

    private AgentSkill finalizeSkill(AgentSkill raw) {
        SkillNameRules.requireValid(raw.getName());
        Map<String, Object> meta = SkillMetadata.normalize(new LinkedHashMap<>(raw.getMetadata()));
        meta.put(SkillMetadata.NAME_KEY, raw.getName());
        meta.put(SkillMetadata.DESCRIPTION_KEY, raw.getDescription());
        validateRequiredTools(SkillMetadata.requiredTools(meta));
        validateKnowledgeCorpora(SkillMetadata.knowledgeCorpora(meta));
        return AgentSkill.builder()
                .name(raw.getName())
                .description(raw.getDescription())
                .skillContent(raw.getSkillContent())
                .source(raw.getSource())
                .metadata(meta)
                .resources(sanitizeTextResources(raw.getResources()))
                .build();
    }

    private void requireUploadBytes(String filename, byte[] bytes) {
        if (filename == null || filename.isBlank()) {
            throw new IllegalArgumentException("filename is required");
        }
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("upload content is empty");
        }
        if (bytes.length > MAX_UPLOAD_BYTES) {
            throw new IllegalArgumentException("upload must not exceed 10 MiB");
        }
    }

    private ExtractedZip extractZip(byte[] bytes) {
        Map<String, String> files = new LinkedHashMap<>();
        long uncompressed = 0L;
        int entries = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                String path = normalizeZipEntryName(entry.getName());
                if (isIgnoredZipNoise(path)) {
                    continue;
                }
                entries++;
                if (entries > MAX_ZIP_ENTRIES) {
                    throw new IllegalArgumentException("zip exceeds max entry count: " + MAX_ZIP_ENTRIES);
                }
                byte[] content = readLimited(zip, MAX_UNCOMPRESSED_BYTES - uncompressed);
                uncompressed += content.length;
                if (uncompressed > MAX_UNCOMPRESSED_BYTES) {
                    throw new IllegalArgumentException(
                            "zip uncompressed size exceeds limit: " + MAX_UNCOMPRESSED_BYTES);
                }
                if (files.containsKey(path)) {
                    throw new IllegalArgumentException("duplicate zip entry: " + path);
                }
                String text = decodeUtf8Text(content);
                if (text == null) {
                    if (isSkillMdPath(path)) {
                        throw new IllegalArgumentException("SKILL.md must be UTF-8 text without NUL");
                    }
                    // gif/png 等：vc_skill_resources 为 text，跳过以免 confirm 时 PG 报 0x00
                    continue;
                }
                files.put(path, text);
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("invalid zip content", e);
        }
        if (files.isEmpty()) {
            throw new IllegalArgumentException("zip is empty");
        }
        String skillPath = findUniqueSkillMd(files);
        String rootPrefix = skillRootPrefix(skillPath);
        String skillMd = files.get(skillPath);
        Map<String, String> resources = new LinkedHashMap<>();
        for (Map.Entry<String, String> file : files.entrySet()) {
            String path = file.getKey();
            if (path.equals(skillPath)) {
                continue;
            }
            if (!rootPrefix.isEmpty() && !path.startsWith(rootPrefix)) {
                throw new IllegalArgumentException(
                        "zip entry outside skill root: " + path);
            }
            String relative = rootPrefix.isEmpty() ? path : path.substring(rootPrefix.length());
            if (relative.isEmpty() || relative.contains("..")) {
                throw new IllegalArgumentException("invalid resource path: " + path);
            }
            resources.put(relative, file.getValue());
        }
        return new ExtractedZip(skillMd, resources);
    }

    private static String findUniqueSkillMd(Map<String, String> files) {
        String found = null;
        for (String path : files.keySet()) {
            if (isSkillMdPath(path)) {
                if (found != null) {
                    throw new IllegalArgumentException("zip must contain exactly one SKILL.md");
                }
                found = path;
            }
        }
        if (found == null) {
            throw new IllegalArgumentException("SKILL.md not found in zip content");
        }
        return found;
    }

    private static boolean isSkillMdPath(String path) {
        int slash = path.lastIndexOf('/');
        String name = slash < 0 ? path : path.substring(slash + 1);
        return SKILL_MD.equals(name);
    }

    /** {@code SKILL.md} → ""；{@code foo/SKILL.md} → {@code foo/}；嵌套超过一层拒绝。 */
    private static String skillRootPrefix(String skillPath) {
        int slash = skillPath.lastIndexOf('/');
        if (slash < 0) {
            return "";
        }
        String parent = skillPath.substring(0, slash);
        if (parent.contains("/")) {
            throw new IllegalArgumentException(
                    "SKILL.md must be at zip root or directly under a single skill directory");
        }
        return parent + "/";
    }

    private static String normalizeZipEntryName(String entryName) {
        if (entryName == null || entryName.isEmpty()) {
            throw new IllegalArgumentException("zip entry name cannot be null or empty");
        }
        String normalized = entryName.replace('\\', '/');
        if (normalized.startsWith("/")) {
            throw new IllegalArgumentException("zip entry name must be a relative path");
        }
        String[] segments = normalized.split("/");
        for (String segment : segments) {
            if ("..".equals(segment)) {
                throw new IllegalArgumentException(
                        "zip entry name must not contain parent directory segments");
            }
        }
        return normalized;
    }

    /** Finder / ditto 常见噪声：不占条目与展开配额，也不进 resources。 */
    static boolean isIgnoredZipNoise(String normalizedPath) {
        if (normalizedPath == null || normalizedPath.isEmpty()) {
            return false;
        }
        String[] segments = normalizedPath.split("/");
        for (String segment : segments) {
            if ("__MACOSX".equals(segment) || ".DS_Store".equals(segment)) {
                return true;
            }
        }
        return false;
    }

    /**
     * PG text / AgentScope resources 只收可落库的 UTF-8 文本。
     * 含 NUL 或非法 UTF-8 时返回 {@code null}（调用方对 SKILL.md 拒绝、对普通资源跳过）。
     */
    static String decodeUtf8Text(byte[] content) {
        if (content == null) {
            return null;
        }
        for (byte b : content) {
            if (b == 0) {
                return null;
            }
        }
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            return decoder.decode(ByteBuffer.wrap(content)).toString();
        } catch (CharacterCodingException ex) {
            return null;
        }
    }

    /** 草稿里可能已带进二进制冒充的 String（含 {@code \\0}），落库前再剥一层。 */
    static Map<String, String> sanitizeTextResources(Map<String, String> resources) {
        if (resources == null || resources.isEmpty()) {
            return Map.of();
        }
        Map<String, String> cleaned = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : resources.entrySet()) {
            String path = entry.getKey();
            String value = entry.getValue();
            if (path == null || path.isBlank() || value == null) {
                continue;
            }
            if (value.indexOf('\0') >= 0) {
                continue;
            }
            cleaned.put(path, value);
        }
        return cleaned;
    }

    private static byte[] readLimited(ZipInputStream zip, long remaining) throws IOException {
        if (remaining <= 0) {
            throw new IllegalArgumentException(
                    "zip uncompressed size exceeds limit: " + MAX_UNCOMPRESSED_BYTES);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        long total = 0L;
        int read;
        while ((read = zip.read(buffer)) != -1) {
            total += read;
            if (total > remaining) {
                throw new IllegalArgumentException(
                        "zip uncompressed size exceeds limit: " + MAX_UNCOMPRESSED_BYTES);
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private void validateRequiredTools(List<String> tools) {
        for (String tool : tools) {
            if (boundTools.get(tool) == null) {
                throw new IllegalArgumentException("unknown requiredTools entry: " + tool);
            }
        }
    }

    private void validateKnowledgeCorpora(List<String> corpora) {
        if (corpora.isEmpty()) {
            return;
        }
        CorpusRegistry registry = corpusRegistry.getIfAvailable();
        if (registry == null) {
            throw new IllegalArgumentException("knowledgeCorpora declared but corpus registry is unavailable");
        }
        for (String key : corpora) {
            CorpusDefinition found = registry.find(CorpusKey.of(key)).orElse(null);
            if (found == null || !found.enabled()) {
                throw new IllegalArgumentException("unknown or disabled knowledgeCorpora entry: " + key);
            }
        }
    }

    public static String toSkillMarkdown(AgentSkill skill) {
        Map<String, Object> meta = SkillMetadata.normalize(new LinkedHashMap<>(skill.getMetadata()));
        meta.put(SkillMetadata.NAME_KEY, skill.getName());
        meta.put(SkillMetadata.DESCRIPTION_KEY, skill.getDescription());
        return MarkdownSkillParser.generate(meta, skill.getSkillContent());
    }

    private record ExtractedZip(String skillMd, Map<String, String> resources) {
    }
}
