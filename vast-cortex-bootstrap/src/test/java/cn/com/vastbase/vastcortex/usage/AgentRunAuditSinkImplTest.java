package cn.com.vastbase.vastcortex.usage;

import cn.com.vastbase.vastcortex.agent.usage.AgentRunAuditRecord;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.platform.usage.dto.AgentRunAuditWriteRequest;
import cn.com.vastbase.vastcortex.platform.usage.service.AgentRunAuditService;
import cn.com.vastbase.vastcortex.platform.usage.support.UsageAuditExecutors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Key 名解析不得在调用线程做 DB 扫描，且写入池内只落库一次。
 */
class AgentRunAuditSinkImplTest {

    private final UsageAuditExecutors executors = new UsageAuditExecutors();

    @AfterEach
    void tearDown() {
        executors.shutdown();
    }

    @Test
    void recordDoesNotLookupKeyOnCallerThread() throws Exception {
        AgentRunAuditService auditService = mock(AgentRunAuditService.class);
        ApiKeyService apiKeyService = mock(ApiKeyService.class);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicBoolean lookupOnCaller = new AtomicBoolean(false);
        Thread caller = Thread.currentThread();
        when(apiKeyService.findNameById("key-1")).thenAnswer(invocation -> {
            if (Thread.currentThread() == caller) {
                lookupOnCaller.set(true);
            }
            started.countDown();
            release.await(2, TimeUnit.SECONDS);
            return "proj";
        });
        doAnswer(invocation -> null).when(auditService).record(any(AgentRunAuditWriteRequest.class));

        AgentRunAuditSinkImpl sink = new AgentRunAuditSinkImpl(auditService, apiKeyService, executors);
        AgentRunAuditRecord record = new AgentRunAuditRecord();
        record.setRunId("run-1");
        record.setApiKeyId("key-1");
        sink.record(record);

        verify(apiKeyService, never()).list();
        verify(apiKeyService, never()).get("key-1");
        assertTrue(started.await(2, TimeUnit.SECONDS));
        assertFalse(lookupOnCaller.get());
        release.countDown();
    }

    @Test
    void recordResolvesNameAndPersistsInSingleTask() throws Exception {
        AgentRunAuditService auditService = mock(AgentRunAuditService.class);
        ApiKeyService apiKeyService = mock(ApiKeyService.class);
        when(apiKeyService.findNameById("key-1")).thenReturn("proj");
        CountDownLatch persisted = new CountDownLatch(1);
        AtomicReference<String> storedName = new AtomicReference<>();
        doAnswer(invocation -> {
            AgentRunAuditWriteRequest request = invocation.getArgument(0);
            storedName.set(request.getApiKeyName());
            persisted.countDown();
            return null;
        }).when(auditService).record(any(AgentRunAuditWriteRequest.class));

        AgentRunAuditSinkImpl sink = new AgentRunAuditSinkImpl(auditService, apiKeyService, executors);
        AgentRunAuditRecord record = new AgentRunAuditRecord();
        record.setRunId("run-2");
        record.setApiKeyId("key-1");
        sink.record(record);

        assertTrue(persisted.await(2, TimeUnit.SECONDS));
        assertEquals("proj", storedName.get());
        verify(auditService, never()).recordAsync(any(AgentRunAuditWriteRequest.class));
        verify(apiKeyService, never()).get("key-1");
    }
}
