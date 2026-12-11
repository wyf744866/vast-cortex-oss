package cn.com.vastbase.vastcortex.agent.config;

import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import cn.com.vastbase.vastcortex.agent.skill.catalog.SkillMetadata;
import io.agentscope.core.skill.AgentSkill;
import io.agentscope.core.skill.repository.AgentSkillRepository;
import io.agentscope.core.skill.repository.ClasspathSkillRepository;
import io.agentscope.harness.agent.tools.ToolsConfig;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ToolsJsonSupportTest {

    private static final String SAMPLE_DENY_JSON =
            "\"write_file\",\"edit_file\",\"memory_save\"";

    @Test
    void classpathToolsJsonLoadsWithoutMcpServers() {
        ToolsJsonSupport support = new ToolsJsonSupport(new ObjectMapper());
        ToolsConfig config = support.loadAndValidate();
        assertEquals(List.of("write_file", "edit_file", "memory_save"), config.getDeny());
        assertTrue(config.getAllow().isEmpty());
    }

    @Test
    void denyIsTakenFromToolsJsonAsIs() throws Exception {
        ToolsJsonSupport support = new ToolsJsonSupport(new ObjectMapper());
        var root = new ObjectMapper().readTree(
                "{\"allow\":[],\"deny\":[\"write_file\",\"edit_file\"]}");
        ToolsConfig config = support.toValidatedConfig(root, "partial-deny");
        assertEquals(List.of("write_file", "edit_file"), config.getDeny());
    }

    @Test
    void mcpServersRejected() throws Exception {
        ToolsJsonSupport support = new ToolsJsonSupport(new ObjectMapper());
        var root = new ObjectMapper().readTree(
                "{\"allow\":[\"search_manual\"],\"deny\":[" + SAMPLE_DENY_JSON + "],\"mcpServers\":{\"x\":{}}}");
        assertThrows(IllegalStateException.class, () -> support.toValidatedConfig(root, "test"));
    }

    @Test
    void allowListMayOmitSearchToolsBeforeMerge() throws Exception {
        ToolsJsonSupport support = new ToolsJsonSupport(new ObjectMapper());
        var root = new ObjectMapper().readTree(
                "{\"allow\":[\"read_file\"],\"deny\":[" + SAMPLE_DENY_JSON + "]}");
        ToolsConfig config = support.toValidatedConfig(root, "partial-deny");
        assertFalse(config.getAllow().contains("search_manual"));
    }

    @Test
    void mergedAllowMustIncludeEnabledCorpusTools() {
        CorpusRegistry registry = mock(CorpusRegistry.class);
        when(registry.listEnabled()).thenReturn(List.of(bundledDefinition(BundledCorpusKeys.MANUAL)));
        ToolsJsonSupport support = new ToolsJsonSupport(new ObjectMapper());
        ToolsConfig base = new ToolsConfig();
        base.setAllow(new ArrayList<>(List.of("read_file")));
        ToolsConfig merged = support.mergeCorpusSearchTools(base, registry);
        assertTrue(merged.getAllow().contains("search_manual"));
    }

    @Test
    void mergeCorpusSearchToolsUnionsEnabledCorpora() {
        CorpusRegistry registry = mock(CorpusRegistry.class);
        when(registry.listEnabled()).thenReturn(List.of(
                bundledDefinition(BundledCorpusKeys.MANUAL),
                bundledDefinition(BundledCorpusKeys.RULE)));
        ToolsJsonSupport support = new ToolsJsonSupport(new ObjectMapper());
        ToolsConfig base = new ToolsConfig();
        base.setAllow(new ArrayList<>(List.of("read_file")));
        ToolsConfig merged = support.mergeCorpusSearchTools(base, registry);
        assertTrue(merged.getAllow().contains("search_rule"));
        assertTrue(merged.getAllow().contains("search_manual"));
        assertFalse(merged.getAllow().contains("search_vastbase_manual"));
        assertFalse(merged.getAllow().contains("search_product_howto"));
    }

    @Test
    void emptyAllowStaysEmptyAfterMerge() {
        CorpusRegistry registry = mock(CorpusRegistry.class);
        when(registry.listEnabled()).thenReturn(List.of(bundledDefinition(BundledCorpusKeys.MANUAL)));
        ToolsJsonSupport support = new ToolsJsonSupport(new ObjectMapper());
        ToolsConfig merged = support.mergeCorpusSearchTools(support.loadAndValidate(), registry);
        assertTrue(merged.getAllow().isEmpty());
        assertTrue(merged.getDeny().contains("write_file"));
    }

    @Test
    void classpathToolsJsonHasNoAllowList() {
        ToolsJsonSupport support = new ToolsJsonSupport(new ObjectMapper());
        assertTrue(support.loadAndValidate().getAllow().isEmpty());
    }

    @Test
    void bundledSkillRequiredToolsMustBeInAllow() throws Exception {
        ToolsJsonSupport support = new ToolsJsonSupport(new ObjectMapper());
        ToolsConfig config = support.loadAndValidate();
        ClasspathSkillRepository bundled = new ClasspathSkillRepository("skills");
        bundled.setWriteable(false);
        support.validateBundledSkillRequiredToolsInAllow(config, bundled);

        AgentSkillRepository synthetic = mock(AgentSkillRepository.class);
        AgentSkill skill = mock(AgentSkill.class);
        when(skill.getMetadata()).thenReturn(Map.of(SkillMetadata.REQUIRED_TOOLS_KEY, List.of("probe_tool")));
        when(synthetic.getAllSkills()).thenReturn(List.of(skill));

        ToolsConfig stripped = new ToolsConfig();
        stripped.setAllow(new ArrayList<>(List.of("read_file")));
        assertThrows(IllegalStateException.class,
                () -> support.validateBundledSkillRequiredToolsInAllow(stripped, synthetic));

        ToolsConfig denied = new ToolsConfig();
        denied.setAllow(List.of("probe_tool"));
        denied.setDeny(new ArrayList<>(List.of("probe_tool")));
        assertThrows(IllegalStateException.class,
                () -> support.validateBundledSkillRequiredToolsInAllow(denied, synthetic));
    }

    private static CorpusDefinition bundledDefinition(CorpusKey key) {
        if (BundledCorpusKeys.MANUAL.equals(key)) {
            return new CorpusDefinition(
                    key,
                    "manual",
                    "manual",
                    CorpusOrigin.BUNDLED,
                    "manual",
                    List.of("target_version"),
                    ChunkPolicy.of(ChunkPolicyType.MANUAL_PDF_STRUCTURE),
                    0,
                    0,
                    true,
                    false);
        }
        return new CorpusDefinition(
                key,
                "rule",
                "rule",
                CorpusOrigin.BUNDLED,
                "convert-rule",
                List.of("source_db"),
                ChunkPolicy.of(ChunkPolicyType.RULE_HEADING),
                0,
                0,
                true,
                false);
    }
}