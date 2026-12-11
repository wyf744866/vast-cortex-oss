package cn.com.vastbase.vastcortex.agent.tool.corpus;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** CorpusSearchTool 仍归属 agent 模块（convert 侧用独立 Handbook 适配器，不依赖本类）。 */
class CorpusSearchToolPackageTest {

    @Test
    void agentCorpusSearchToolRemainsInAgentModule() {
        assertTrue(CorpusSearchTool.class.getPackageName().contains(".agent."));
    }
}
