package cn.com.vastbase.vastcortex.agent.context;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KnowledgeContextResolverTest {

    @Test
    void requestHeaderOverridesSiteDefault() {
        RagProperties ragProperties = new RagProperties();
        ragProperties.getDefaultFilters().setValues(Map.of("target_version", "2.2.15"));
        AgentProperties agentProperties = new AgentProperties();
        KnowledgeContextResolver resolver = new KnowledgeContextResolver(agentProperties, ragProperties);

        KnowledgeCallContext ctx = resolver.resolve(Map.of("X-Target-Db-Version", "3.0.9"));

        assertEquals("3.0.9", ctx.filter("target_version"));
    }

    @Test
    void sourceDbFromHeader() {
        KnowledgeContextResolver resolver = new KnowledgeContextResolver(
                new AgentProperties(), new RagProperties());
        KnowledgeCallContext ctx = resolver.resolve(Map.of("X-Source-Db", "oracle"));
        assertEquals("oracle", ctx.filter("source_db"));
    }

    @Test
    void configuredHeaderMappingSupportsNewFilterKey() {
        AgentProperties agentProperties = new AgentProperties();
        Map<String, String> headers = new LinkedHashMap<>(agentProperties.getKnowledgeFilterHeaders());
        headers.put("product_line", "X-Product-Line");
        agentProperties.setKnowledgeFilterHeaders(headers);
        KnowledgeContextResolver resolver = new KnowledgeContextResolver(agentProperties, new RagProperties());

        KnowledgeCallContext ctx = resolver.resolve(Map.of("X-Product-Line", "dts"));

        assertEquals("dts", ctx.filter("product_line"));
    }

    @Test
    void genericFilterHeaderPassthrough() {
        KnowledgeContextResolver resolver = new KnowledgeContextResolver(
                new AgentProperties(), new RagProperties());
        KnowledgeCallContext ctx = resolver.resolve(Map.of("X-Filter-product_line", "edge"));

        assertEquals("edge", ctx.filter("product_line"));
    }

    @Test
    void configuredHeaderOverridesGenericFilterHeader() {
        AgentProperties agentProperties = new AgentProperties();
        Map<String, String> headers = new LinkedHashMap<>(agentProperties.getKnowledgeFilterHeaders());
        headers.put("target_version", "X-Target-Db-Version");
        agentProperties.setKnowledgeFilterHeaders(headers);
        KnowledgeContextResolver resolver = new KnowledgeContextResolver(agentProperties, new RagProperties());

        KnowledgeCallContext ctx = resolver.resolve(Map.of(
                "X-Target-Db-Version", "3.0.9",
                "X-Filter-target_version", "ignored"));

        assertEquals("3.0.9", ctx.filter("target_version"));
    }
}
