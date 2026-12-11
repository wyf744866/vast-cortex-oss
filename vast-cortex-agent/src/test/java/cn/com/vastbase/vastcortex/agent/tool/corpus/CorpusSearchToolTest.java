package cn.com.vastbase.vastcortex.agent.tool.corpus;

import cn.com.vastbase.vastcortex.agent.context.KnowledgeCallContext;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeQuery;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeRetrieve;
import cn.com.vastbase.vastcortex.rag.api.RetrievalHit;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.message.ContentBlock;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.message.ToolUseBlock;
import io.agentscope.core.tool.ToolCallParam;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CorpusSearchToolTest {

  private static final CorpusDefinition MANUAL_DEF = new CorpusDefinition(
          BundledCorpusKeys.MANUAL,
          "manual",
          "manual corpus",
          CorpusOrigin.BUNDLED,
          "manual",
          List.of("target_version"),
          ChunkPolicy.of(ChunkPolicyType.MANUAL_PDF_STRUCTURE),
          0,
          0,
          true,
          false);

  private static final CorpusDefinition RULE_DEF = new CorpusDefinition(
          BundledCorpusKeys.RULE,
          "rule",
          "convert 转换规则语料库",
          CorpusOrigin.BUNDLED,
          "convert-rule",
          List.of("source_db"),
          ChunkPolicy.of(ChunkPolicyType.RULE_HEADING),
          0,
          0,
          true,
          false);

  @Test
  void descriptionAndSchemaExposeDeclaredFilterKeys() {
    assertExposesFilter(RULE_DEF, "source_db");
    assertExposesFilter(MANUAL_DEF, "target_version");
  }

  @Test
  void toolFilterArgOverridesSessionContext() {
    AtomicReference<Map<String, String>> captured = new AtomicReference<>();
    CorpusSearchTool tool = newTool(MANUAL_DEF, capturingRetrieve(captured));
    ToolCallParam param = callParam(
            tool,
            Map.of("query", "create table", "target_version", "3.1.0"),
            sessionContext(Map.of("target_version", "3.0.9")));
    tool.callAsync(param).block();
    assertEquals("3.1.0", captured.get().get("target_version"));
  }

  @Test
  void usesSourceDbFromToolArgWithoutSessionContext() {
    AtomicReference<Map<String, String>> captured = new AtomicReference<>();
    CorpusSearchTool tool = newTool(RULE_DEF, capturingRetrieve(captured));
    ToolCallParam param = callParam(
            tool,
            Map.of("query", "NUMBER(p,s)", "source_db", "oracle"),
            null);
    tool.callAsync(param).block();
    assertEquals("oracle", captured.get().get("source_db"));
  }

  @Test
  void usesTargetVersionFromRuntimeContext() {
    AtomicReference<Map<String, String>> captured = new AtomicReference<>();
    CorpusSearchTool tool = newTool(MANUAL_DEF, capturingRetrieve(captured));
    ToolCallParam param = callParam(
            tool,
            Map.of("query", "create table"),
            sessionContext(Map.of("target_version", "3.0.9")));
    tool.callAsync(param).block();
    assertEquals("3.0.9", captured.get().get("target_version"));
  }

  @Test
  void concurrentSessionsDoNotShareFilters() throws Exception {
    KnowledgeRetrieve retrieve = mock(KnowledgeRetrieve.class);
    AtomicReference<String> versionA = new AtomicReference<>();
    AtomicReference<String> versionB = new AtomicReference<>();
    when(retrieve.search(any(KnowledgeQuery.class))).thenAnswer(inv -> {
      KnowledgeQuery query = inv.getArgument(0);
      String version = query.filters().get("target_version");
      if ("3.0.9".equals(version)) {
        versionA.set(version);
      }
      if ("3.1.0".equals(version)) {
        versionB.set(version);
      }
      return RetrievalHit.miss();
    });
    CorpusSearchTool tool = newTool(MANUAL_DEF, retrieve);
    CountDownLatch start = new CountDownLatch(1);
    CountDownLatch done = new CountDownLatch(2);
    ExecutorService pool = Executors.newFixedThreadPool(2);
    pool.execute(() -> invoke(tool, "3.0.9", start, done, versionA));
    pool.execute(() -> invoke(tool, "3.1.0", start, done, versionB));
    start.countDown();
    assertTrue(done.await(5, TimeUnit.SECONDS));
    pool.shutdownNow();
    assertEquals("3.0.9", versionA.get());
    assertEquals("3.1.0", versionB.get());
  }

  private static void assertExposesFilter(CorpusDefinition def, String filterKey) {
    CorpusSearchTool tool = newTool(def, mock(KnowledgeRetrieve.class));
    assertTrue(tool.getDescription().contains(filterKey));
    assertTrue(((Map<?, ?>) tool.getParameters().get("properties")).containsKey(filterKey));
  }

  private static void invoke(
          CorpusSearchTool tool,
          String targetVersion,
          CountDownLatch start,
          CountDownLatch done,
          AtomicReference<String> sink) {
    try {
      start.await(5, TimeUnit.SECONDS);
      ToolCallParam param = callParam(
              tool,
              Map.of("query", "x"),
              sessionContext(Map.of("target_version", targetVersion), "s-" + targetVersion));
      ToolResultBlock result = tool.callAsync(param).block();
      assertTrue(extractText(result).contains("未命中"));
      sink.set(targetVersion);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } finally {
      done.countDown();
    }
  }

  private static String extractText(ToolResultBlock result) {
    if (result == null || result.getOutput() == null) {
      return "";
    }
    StringBuilder sb = new StringBuilder();
    for (ContentBlock block : result.getOutput()) {
      if (block instanceof TextBlock textBlock) {
        sb.append(textBlock.getText());
      }
    }
    return sb.toString();
  }

  private static KnowledgeRetrieve capturingRetrieve(AtomicReference<Map<String, String>> captured) {
    KnowledgeRetrieve retrieve = mock(KnowledgeRetrieve.class);
    when(retrieve.search(any(KnowledgeQuery.class))).thenAnswer(inv -> {
      KnowledgeQuery query = inv.getArgument(0);
      captured.set(query.filters());
      return RetrievalHit.miss();
    });
    return retrieve;
  }

  private static RuntimeContext sessionContext(Map<String, String> filters) {
    return sessionContext(filters, "s");
  }

  private static RuntimeContext sessionContext(Map<String, String> filters, String sessionId) {
    return RuntimeContext.builder()
            .userId("u")
            .sessionId(sessionId)
            .put(KnowledgeCallContext.class, new KnowledgeCallContext(filters))
            .build();
  }

  private static ToolCallParam callParam(
          CorpusSearchTool tool,
          Map<String, Object> input,
          RuntimeContext runtimeContext) {
    ToolCallParam.Builder builder = ToolCallParam.builder()
            .toolUseBlock(new ToolUseBlock("id", tool.getName(), input))
            .input(input);
    if (runtimeContext != null) {
      builder.runtimeContext(runtimeContext);
    }
    return builder.build();
  }

  private static CorpusSearchTool newTool(CorpusDefinition def, KnowledgeRetrieve retrieve) {
    CorpusRegistry registry = mock(CorpusRegistry.class);
    when(registry.find(def.key())).thenReturn(Optional.of(def));
    return new CorpusSearchTool(
            CorpusToolConstants.toolNameForCorpus(def.key().value()),
            def.key(),
            registry,
            retrieve);
  }
}
