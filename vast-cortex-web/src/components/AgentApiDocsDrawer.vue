<script setup lang="ts">
import { NButton, NDrawer, NDrawerContent, NTabs, NTabPane, useMessage } from 'naive-ui'
import { computed, ref, watch } from 'vue'
import { copyTextSync } from '@/utils/copyText'

const props = defineProps<{
  show: boolean
  agentId: string
  enabled: boolean
}>()

const emit = defineEmits<{
  (e: 'update:show', value: boolean): void
}>()

const message = useMessage()
const activeTab = ref<'overview' | 'agui' | 'protocol' | 'history' | 'errors'>('overview')

const KEY_PLACEHOLDER = 'vc_YOUR_API_KEY'
const END_USER_PLACEHOLDER = 'default'
const THREAD_PLACEHOLDER = 'thread-1'
const TASK_PLACEHOLDER = 'task-1'
const RUN_PLACEHOLDER = 'run-1'
const RUN_FOLLOWUP_PLACEHOLDER = 'run-2'
const INTERRUPT_PLACEHOLDER = 'int_01HXYZ'
const TOOL_CALL_PLACEHOLDER = 'call_01HXYZ'
const BASE_URL = 'http://localhost:18085'

const disabledHint = computed(() =>
  props.enabled ? '' : '当前智能体已禁用，文档仍可查看，但调用会被拒绝。',
)

const aguiPath = computed(() => `/api/v1/agui/${props.agentId}`)

const commonHeaders = computed(
  () =>
    `-H "Authorization: Bearer ${KEY_PLACEHOLDER}" \\
  -H "X-End-User-Id: ${END_USER_PLACEHOLDER}"`,
)

const jsonHeaders = computed(
  () => `${commonHeaders.value} \\
  -H "Content-Type: application/json"`,
)

const aguiCurl = computed(() => {
  return `curl -N -X POST "${BASE_URL}${aguiPath.value}" \\
  ${jsonHeaders.value} \\
  -d '{
    "threadId": "${THREAD_PLACEHOLDER}",
    "runId": "${RUN_PLACEHOLDER}",
    "messages": [{ "id": "m1", "role": "user", "content": "你好" }]
  }'`
})

const aguiFollowUpCurl = computed(() => {
  return `curl -N -X POST "${BASE_URL}${aguiPath.value}" \\
  ${jsonHeaders.value} \\
  -d '{
    "threadId": "${THREAD_PLACEHOLDER}",
    "runId": "${RUN_FOLLOWUP_PLACEHOLDER}",
    "messages": [{ "id": "m2", "role": "user", "content": "我上一句问了什么？" }]
  }'`
})

const aguiResumeCurl = computed(() => {
  return `curl -N -X POST "${BASE_URL}${aguiPath.value}" \\
  ${jsonHeaders.value} \\
  -d '{
    "threadId": "${THREAD_PLACEHOLDER}",
    "runId": "${RUN_FOLLOWUP_PLACEHOLDER}",
    "messages": [],
    "resume": [{
      "interruptId": "${INTERRUPT_PLACEHOLDER}",
      "status": "resolved",
      "payload": { "approved": true }
    }]
  }'`
})

const aguiStreamSample = `data: {"type":"RUN_STARTED","threadId":"${THREAD_PLACEHOLDER}","runId":"${RUN_PLACEHOLDER}"}

data: {"type":"TEXT_MESSAGE_START","threadId":"${THREAD_PLACEHOLDER}","runId":"${RUN_PLACEHOLDER}","messageId":"msg_1","role":"assistant"}

data: {"type":"TEXT_MESSAGE_CONTENT","threadId":"${THREAD_PLACEHOLDER}","runId":"${RUN_PLACEHOLDER}","messageId":"msg_1","delta":"你好"}

data: {"type":"TEXT_MESSAGE_CONTENT","threadId":"${THREAD_PLACEHOLDER}","runId":"${RUN_PLACEHOLDER}","messageId":"msg_1","delta":"，我是助手"}

data: {"type":"TEXT_MESSAGE_END","threadId":"${THREAD_PLACEHOLDER}","runId":"${RUN_PLACEHOLDER}","messageId":"msg_1"}

data: {"type":"RUN_FINISHED","threadId":"${THREAD_PLACEHOLDER}","runId":"${RUN_PLACEHOLDER}","outcome":{"type":"success"}}
`

const aguiInterruptSample = `data: {"type":"TOOL_CALL_START","threadId":"${THREAD_PLACEHOLDER}","runId":"${RUN_PLACEHOLDER}","toolCallId":"${TOOL_CALL_PLACEHOLDER}","toolCallName":"shell_exec"}

data: {"type":"RUN_FINISHED","threadId":"${THREAD_PLACEHOLDER}","runId":"${RUN_PLACEHOLDER}","outcome":{"type":"interrupt","interrupts":[{"id":"${INTERRUPT_PLACEHOLDER}","reason":"tool_call","toolCallId":"${TOOL_CALL_PLACEHOLDER}","message":"需要确认执行工具"}]}}
`

const protocolSubmitCurl = computed(() => {
  return `curl -X POST "${BASE_URL}/api/v1/tasks" \\
  ${jsonHeaders.value} \\
  -d '{
    "agent_id": "${props.agentId}",
    "task_id": "${TASK_PLACEHOLDER}",
    "input": "总结一下 Vastbase 的分区表",
    "context": { "stream": true, "detail": "full" }
  }'`
})

const protocolWaitCurl = computed(() => {
  return `curl "${BASE_URL}/api/v1/tasks/${TASK_PLACEHOLDER}/wait?timeout_seconds=120" \\
  ${commonHeaders.value}`
})

const protocolResumeCurl = computed(() => {
  return `curl -X POST "${BASE_URL}/api/v1/tasks/${TASK_PLACEHOLDER}/resume" \\
  ${jsonHeaders.value} \\
  -d '{
    "decisions": [{
      "toolCallId": "${TOOL_CALL_PLACEHOLDER}",
      "approved": true,
      "reason": "允许执行"
    }]
  }'`
})

const protocolEventsCurl = computed(() => {
  return `curl -N "${BASE_URL}/api/v1/tasks/${TASK_PLACEHOLDER}/events?from_seq=0" \\
  ${commonHeaders.value}`
})

const historyListCurl = computed(() => {
  return `curl "${BASE_URL}/api/v1/public/sessions?source=agui&limit=20" \\
  ${commonHeaders.value}`
})

const historyMessagesCurl = computed(() => {
  return `curl "${BASE_URL}/api/v1/public/sessions/${THREAD_PLACEHOLDER}/messages?source=agui&limit=50" \\
  ${commonHeaders.value}`
})

const historyListSample = `{
  "historyEnabled": true,
  "source": "agui",
  "items": [{
    "id": "${THREAD_PLACEHOLDER}",
    "title": "你好",
    "preview": "你好，我是助手",
    "source": "agui",
    "agentId": "default-assistant",
    "updatedAt": 1731484800000,
    "createdAt": 1731484700000
  }]
}`

function copyText(text: string) {
  if (copyTextSync(text)) {
    message.success('已复制')
  } else {
    message.error('复制失败')
  }
}

function copyPath(path: string) {
  copyText(path)
}

watch(
  () => props.show,
  (open) => {
    if (open) {
      activeTab.value = 'overview'
    }
  },
)
</script>

<template>
  <NDrawer
    :show="show"
    :width="760"
    placement="right"
    @update:show="(v) => emit('update:show', v)"
  >
    <NDrawerContent closable :native-scrollbar="false">
      <template #header>
        <div class="api-docs-header">
          <div class="api-docs-header-title">API 接入文档</div>
          <code class="api-docs-agent-id">{{ agentId }}</code>
        </div>
      </template>

      <div class="api-docs-body">
        <p v-if="disabledHint" class="api-docs-banner api-docs-banner-warn">
          {{ disabledHint }}
        </p>

        <NTabs v-model:value="activeTab" type="line" animated class="api-docs-tabs">
          <NTabPane name="overview" tab="选型与鉴权">
            <section class="api-docs-section">
              <p class="api-docs-lead">
                对外编排提供两套协议：聊天过程可见用 AG-UI；提交后等待结果用 Agent Protocol。
              </p>

              <div class="api-docs-base">
                <span class="api-docs-base-label">Base URL</span>
                <code class="api-docs-base-value">{{ BASE_URL }}</code>
                <NButton size="tiny" quaternary @click="copyPath(BASE_URL)">复制</NButton>
              </div>
              <p class="api-docs-muted">按实际部署替换主机；路径均挂在 <code>/api/v1</code> 下。</p>

              <h3>何时用哪个</h3>
              <div class="api-docs-proto-grid">
                <button
                  type="button"
                  class="api-docs-proto-card"
                  @click="activeTab = 'agui'"
                >
                  <div class="api-docs-proto-name">AG-UI</div>
                  <p>多轮对话、工具过程 UI、人工审批（HITL）</p>
                  <ul>
                    <li>仅 SSE，无 blocking</li>
                    <li>会话 id：<code>threadId</code></li>
                    <li>HITL：同端点 <code>resume[]</code></li>
                  </ul>
                  <span class="api-docs-proto-link">查看 AG-UI →</span>
                </button>
                <button
                  type="button"
                  class="api-docs-proto-card"
                  @click="activeTab = 'protocol'"
                >
                  <div class="api-docs-proto-name">Agent Protocol</div>
                  <p>流水线、批跑、等待终态</p>
                  <ul>
                    <li>JSON + 可选 events SSE</li>
                    <li>会话 id：<code>task_id</code></li>
                    <li>HITL：<code>POST /api/v1/tasks/{task_id}/resume</code></li>
                  </ul>
                  <span class="api-docs-proto-link">查看 Protocol →</span>
                </button>
              </div>
              <p class="api-docs-muted">
                查看历史接口见「历史」页
                <code>/api/v1/public/sessions</code>。
              </p>

              <h3>鉴权</h3>
              <div class="api-docs-table-wrap">
                <table class="api-docs-table">
                  <thead>
                    <tr>
                      <th>Header</th>
                      <th>必填</th>
                      <th>说明</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr>
                      <td><code>Authorization</code></td>
                      <td><span class="vc-badge vc-badge-danger">必填</span></td>
                      <td><code>Bearer vc_…</code> 业务 API Key；控制台 JWT 无效</td>
                    </tr>
                    <tr>
                      <td><code>X-End-User-Id</code></td>
                      <td><span class="vc-badge vc-badge-neutral">可选</span></td>
                      <td>终端用户，缺省 <code>default</code>；与 Key 一起决定会话归属</td>
                    </tr>
                    <tr>
                      <td><code>Content-Type</code></td>
                      <td><span class="vc-badge vc-badge-neutral">POST</span></td>
                      <td><code>application/json</code></td>
                    </tr>
                  </tbody>
                </table>
              </div>
              <div class="api-docs-callout">
                任一有效 Key 可调用所有<strong>启用</strong>的编排 Agent；禁用即停用。
                报文自报身份（Protocol <code>context.user_id</code>、AG-UI
                <code>forwardedProps</code>）不会覆盖服务端解析结果。
              </div>
            </section>
          </NTabPane>

          <NTabPane name="agui" tab="AG-UI">
            <section class="api-docs-section">
              <p class="api-docs-lead">
                发起一轮对话，以 SSE 返回 AG-UI 事件。读 <code>data:</code> 行、按
                <code>type</code> 分发、拼接文本增量。
              </p>

              <div class="api-docs-endpoint-block">
                <div class="api-docs-endpoint">
                  <span class="api-docs-method api-docs-method-post">POST</span>
                  <code class="api-docs-path">{{ aguiPath }}</code>
                  <NButton size="tiny" quaternary @click="copyPath(aguiPath)">复制</NButton>
                </div>
                <div class="api-docs-meta-row">
                  <span class="api-docs-meta-label">响应</span>
                  <code class="api-docs-meta-value">text/event-stream</code>
                  <span class="api-docs-meta-tip">SSE 流式；测试请加 <code>curl -N</code>，避免缓冲</span>
                </div>
              </div>

              <h3>Request Body</h3>
              <p class="api-docs-muted">AG-UI <code>RunAgentInput</code></p>
              <div class="api-docs-table-wrap">
                <table class="api-docs-table">
                  <thead>
                    <tr>
                      <th>字段</th>
                      <th>类型</th>
                      <th>必填</th>
                      <th>说明</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr>
                      <td><code>threadId</code></td>
                      <td>string</td>
                      <td><span class="vc-badge vc-badge-danger">必填</span></td>
                      <td>会话 id。首轮创建并冻结快照，后续同 id 续聊</td>
                    </tr>
                    <tr>
                      <td><code>runId</code></td>
                      <td>string</td>
                      <td><span class="vc-badge vc-badge-danger">必填</span></td>
                      <td>本轮 run id；每轮换新值</td>
                    </tr>
                    <tr>
                      <td><code>messages</code></td>
                      <td>Message[]</td>
                      <td><span class="vc-badge vc-badge-warning">二选一</span></td>
                      <td>至少一条 <code>role=user</code>；只取<strong>最后一条 user</strong></td>
                    </tr>
                    <tr>
                      <td><code>messages[].id</code></td>
                      <td>string</td>
                      <td><span class="vc-badge vc-badge-neutral">建议</span></td>
                      <td>消息 id</td>
                    </tr>
                    <tr>
                      <td><code>messages[].role</code></td>
                      <td>string</td>
                      <td><span class="vc-badge vc-badge-danger">必填</span></td>
                      <td>本轮有效输入为 <code>user</code></td>
                    </tr>
                    <tr>
                      <td><code>messages[].content</code></td>
                      <td>string</td>
                      <td><span class="vc-badge vc-badge-danger">必填</span></td>
                      <td>用户文本</td>
                    </tr>
                    <tr>
                      <td><code>resume</code></td>
                      <td>Resume[]</td>
                      <td><span class="vc-badge vc-badge-warning">HITL</span></td>
                      <td>回答 <code>outcome.interrupts[]</code>；须覆盖全部未决项</td>
                    </tr>
                    <tr>
                      <td><code>resume[].interruptId</code></td>
                      <td>string</td>
                      <td><span class="vc-badge vc-badge-danger">必填</span></td>
                      <td>对应 interrupt 的 <code>id</code></td>
                    </tr>
                    <tr>
                      <td><code>resume[].status</code></td>
                      <td>string</td>
                      <td><span class="vc-badge vc-badge-danger">必填</span></td>
                      <td><code>resolved</code>（含拒绝）或 <code>cancelled</code></td>
                    </tr>
                    <tr>
                      <td><code>resume[].payload</code></td>
                      <td>object</td>
                      <td><span class="vc-badge vc-badge-neutral">resolved</span></td>
                      <td><code>{ "approved": true|false }</code></td>
                    </tr>
                    <tr>
                      <td><code>state</code> / <code>forwardedProps</code></td>
                      <td>object</td>
                      <td><span class="vc-badge vc-badge-neutral">可选</span></td>
                      <td>透传；不参与身份判定</td>
                    </tr>
                  </tbody>
                </table>
              </div>

              <h3>如何解析 SSE</h3>
              <ul class="api-docs-list">
                <li>业务事件：一行 <code>data:</code> + JSON，后跟空行</li>
                <li>用 JSON 的 <code>type</code> 分发（不是 Dify 的 <code>event</code>）</li>
                <li>跳过非 <code>data:</code> 行（含 <code>: keepalive</code> comment）</li>
                <li>首个 <code>data:</code> 表示已接受；流中失败看 <code>RUN_ERROR</code></li>
              </ul>

              <h3>事件一览</h3>
              <div class="api-docs-table-wrap">
                <table class="api-docs-table">
                  <thead>
                    <tr>
                      <th>type</th>
                      <th>何时</th>
                      <th>关键字段</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr>
                      <td><code>RUN_STARTED</code></td>
                      <td>本轮开始</td>
                      <td><code>threadId</code> <code>runId</code></td>
                    </tr>
                    <tr>
                      <td><code>TEXT_MESSAGE_START</code></td>
                      <td>助手文本开始</td>
                      <td><code>messageId</code> <code>role</code></td>
                    </tr>
                    <tr>
                      <td><code>TEXT_MESSAGE_CONTENT</code></td>
                      <td>文本增量</td>
                      <td><code>delta</code>（按序拼接）</td>
                    </tr>
                    <tr>
                      <td><code>TEXT_MESSAGE_END</code></td>
                      <td>该条文本结束</td>
                      <td><code>messageId</code></td>
                    </tr>
                    <tr>
                      <td><code>TOOL_CALL_*</code></td>
                      <td>工具调用</td>
                      <td><code>toolCallId</code> <code>toolCallName</code> <code>content</code></td>
                    </tr>
                    <tr>
                      <td><code>RUN_FINISHED</code></td>
                      <td>结束或 HITL 暂停</td>
                      <td><code>outcome.type=success|interrupt</code></td>
                    </tr>
                    <tr>
                      <td><code>RUN_ERROR</code></td>
                      <td>失败（无 RUN_FINISHED）</td>
                      <td><code>code</code> <code>message</code></td>
                    </tr>
                  </tbody>
                </table>
              </div>
              <div class="api-docs-callout">
                最小拼装：拼接 <code>TEXT_MESSAGE_CONTENT.delta</code>；
                <code>RUN_FINISHED</code>（success）或 <code>RUN_ERROR</code> 为本轮结束。
                <code>outcome.type=interrupt</code> 时保存 <code>interrupts[].id</code> 再 resume。
              </div>

              <div class="api-docs-code-block">
                <div class="api-docs-code-head">
                  <span>流式样例 · 成功</span>
                  <NButton size="tiny" quaternary @click="copyText(aguiStreamSample)">复制</NButton>
                </div>
                <pre class="api-docs-code">{{ aguiStreamSample }}</pre>
              </div>

              <div class="api-docs-code-block">
                <div class="api-docs-code-head">
                  <span>流式样例 · HITL 暂停</span>
                  <NButton size="tiny" quaternary @click="copyText(aguiInterruptSample)">复制</NButton>
                </div>
                <pre class="api-docs-code">{{ aguiInterruptSample }}</pre>
              </div>

              <h3>多轮与 HITL</h3>
              <ul class="api-docs-list">
                <li>同 <code>threadId</code> 续聊；每轮新 <code>runId</code></li>
                <li>回传整段历史也只消费最后一条 user</li>
                <li>同 thread 换 path <code>agentId</code> → 400；同会话并发 → 409</li>
                <li>断线即停并释放锁；可立刻再开一轮</li>
                <li><code>approved: true</code> 执行工具；<code>false</code> 拒绝后模型继续</li>
                <li>resume 轮建议空 <code>messages</code></li>
              </ul>

              <div class="api-docs-code-block">
                <div class="api-docs-code-head">
                  <span>首轮 curl</span>
                  <NButton size="tiny" quaternary @click="copyText(aguiCurl)">复制</NButton>
                </div>
                <pre class="api-docs-code">{{ aguiCurl }}</pre>
              </div>

              <div class="api-docs-code-block">
                <div class="api-docs-code-head">
                  <span>多轮续聊 curl</span>
                  <NButton size="tiny" quaternary @click="copyText(aguiFollowUpCurl)">复制</NButton>
                </div>
                <pre class="api-docs-code">{{ aguiFollowUpCurl }}</pre>
              </div>

              <div class="api-docs-code-block">
                <div class="api-docs-code-head">
                  <span>HITL resume curl</span>
                  <NButton size="tiny" quaternary @click="copyText(aguiResumeCurl)">复制</NButton>
                </div>
                <pre class="api-docs-code">{{ aguiResumeCurl }}</pre>
              </div>
            </section>
          </NTabPane>

          <NTabPane name="protocol" tab="Agent Protocol">
            <section class="api-docs-section">
              <p class="api-docs-lead">
                任务型调用：提交 → 等待 / 订事件 / 取消 / HITL。
                base path 配成 <code>…/api/v1</code> 即可挂官方客户端。
              </p>

              <h3>端点</h3>
              <div class="api-docs-table-wrap">
                <table class="api-docs-table">
                  <thead>
                    <tr>
                      <th>方法</th>
                      <th>路径</th>
                      <th>说明</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr>
                      <td><span class="api-docs-method api-docs-method-post">POST</span></td>
                      <td><code>/api/v1/tasks</code></td>
                      <td>提交 → <code>{ task_id, status: "pending" }</code></td>
                    </tr>
                    <tr>
                      <td><span class="api-docs-method api-docs-method-get">GET</span></td>
                      <td><code>/api/v1/tasks/{task_id}</code></td>
                      <td>任务快照（不是聊天消息）</td>
                    </tr>
                    <tr>
                      <td><span class="api-docs-method api-docs-method-get">GET</span></td>
                      <td><code>/api/v1/tasks/{task_id}/wait</code></td>
                      <td>阻塞到终态或待确认；<code>timeout_seconds</code> &gt; 0</td>
                    </tr>
                    <tr>
                      <td><span class="api-docs-method api-docs-method-post">POST</span></td>
                      <td><code>/api/v1/tasks/{task_id}/cancel</code></td>
                      <td>取消</td>
                    </tr>
                    <tr>
                      <td><span class="api-docs-method api-docs-method-get">GET</span></td>
                      <td><code>/api/v1/tasks/{task_id}/events</code></td>
                      <td>SSE；<code>from_seq</code> / <code>Last-Event-ID</code></td>
                    </tr>
                    <tr>
                      <td><span class="api-docs-method api-docs-method-post">POST</span></td>
                      <td><code>/api/v1/tasks/{task_id}/resume</code></td>
                      <td>HITL；非待确认 / 重启后 → 409</td>
                    </tr>
                  </tbody>
                </table>
              </div>

              <h3>Submit Body</h3>
              <div class="api-docs-table-wrap">
                <table class="api-docs-table">
                  <thead>
                    <tr>
                      <th>字段</th>
                      <th>必填</th>
                      <th>说明</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr>
                      <td><code>agent_id</code></td>
                      <td><span class="vc-badge vc-badge-danger">必填</span></td>
                      <td>已代入当前 <code>{{ agentId }}</code></td>
                    </tr>
                    <tr>
                      <td><code>input</code></td>
                      <td><span class="vc-badge vc-badge-danger">必填</span></td>
                      <td>本轮用户输入</td>
                    </tr>
                    <tr>
                      <td><code>task_id</code></td>
                      <td><span class="vc-badge vc-badge-neutral">可选</span></td>
                      <td>省略则生成；同 Key 重复 → 409</td>
                    </tr>
                    <tr>
                      <td><code>context.detail</code></td>
                      <td><span class="vc-badge vc-badge-neutral">可选</span></td>
                      <td><code>status</code> / <code>full</code> / <code>verbose</code></td>
                    </tr>
                    <tr>
                      <td><code>context.stream</code></td>
                      <td><span class="vc-badge vc-badge-neutral">可选</span></td>
                      <td>是否期望事件流细节</td>
                    </tr>
                  </tbody>
                </table>
              </div>

              <h3>Resume Body</h3>
              <div class="api-docs-callout">
                <code>decisions[]</code>：每项含 <code>toolCallId</code>（或
                <code>tool_call_id</code>）、<code>approved</code>、可选 <code>reason</code>
              </div>

              <div class="api-docs-code-block">
                <div class="api-docs-code-head">
                  <span>提交 curl</span>
                  <NButton size="tiny" quaternary @click="copyText(protocolSubmitCurl)">复制</NButton>
                </div>
                <pre class="api-docs-code">{{ protocolSubmitCurl }}</pre>
              </div>

              <div class="api-docs-code-block">
                <div class="api-docs-code-head">
                  <span>等待 curl</span>
                  <NButton size="tiny" quaternary @click="copyText(protocolWaitCurl)">复制</NButton>
                </div>
                <pre class="api-docs-code">{{ protocolWaitCurl }}</pre>
              </div>

              <div class="api-docs-code-block">
                <div class="api-docs-code-head">
                  <span>事件流 curl</span>
                  <NButton size="tiny" quaternary @click="copyText(protocolEventsCurl)">复制</NButton>
                </div>
                <pre class="api-docs-code">{{ protocolEventsCurl }}</pre>
              </div>

              <div class="api-docs-code-block">
                <div class="api-docs-code-head">
                  <span>HITL resume curl</span>
                  <NButton size="tiny" quaternary @click="copyText(protocolResumeCurl)">复制</NButton>
                </div>
                <pre class="api-docs-code">{{ protocolResumeCurl }}</pre>
              </div>
            </section>
          </NTabPane>

          <NTabPane name="history" tab="历史">
            <section class="api-docs-section">
              <p class="api-docs-lead">
                AG-UI 只有 Run，Protocol GET task 是任务快照。平台按已落库记录提供查询。
              </p>

              <h3>列会话</h3>
              <div class="api-docs-endpoint">
                <span class="api-docs-method api-docs-method-get">GET</span>
                <code class="api-docs-path">/api/v1/public/sessions</code>
              </div>
              <div class="api-docs-table-wrap">
                <table class="api-docs-table">
                  <thead>
                    <tr>
                      <th>参数</th>
                      <th>必填</th>
                      <th>说明</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr>
                      <td><code>source</code></td>
                      <td><span class="vc-badge vc-badge-danger">必填</span></td>
                      <td><code>agui</code> 或 <code>agent_protocol</code></td>
                    </tr>
                    <tr>
                      <td><code>limit</code></td>
                      <td><span class="vc-badge vc-badge-neutral">可选</span></td>
                      <td>条数上限</td>
                    </tr>
                  </tbody>
                </table>
              </div>

              <div class="api-docs-code-block">
                <div class="api-docs-code-head">
                  <span>响应样例</span>
                  <NButton size="tiny" quaternary @click="copyText(historyListSample)">复制</NButton>
                </div>
                <pre class="api-docs-code">{{ historyListSample }}</pre>
              </div>

              <h3>读消息</h3>
              <div class="api-docs-endpoint">
                <span class="api-docs-method api-docs-method-get">GET</span>
                <code class="api-docs-path">/api/v1/public/sessions/{sessionId}/messages</code>
              </div>
              <ul class="api-docs-list">
                <li><code>sessionId</code> = AG-UI <code>threadId</code> 或 Protocol <code>task_id</code></li>
                <li><code>source</code> 须与落库一致，否则 404</li>
                <li>范围：当前 Key + <code>X-End-User-Id</code></li>
                <li>控制台 JWT 会话列表不会出现这些对外会话</li>
              </ul>

              <div class="api-docs-code-block">
                <div class="api-docs-code-head">
                  <span>列会话 curl</span>
                  <NButton size="tiny" quaternary @click="copyText(historyListCurl)">复制</NButton>
                </div>
                <pre class="api-docs-code">{{ historyListCurl }}</pre>
              </div>

              <div class="api-docs-code-block">
                <div class="api-docs-code-head">
                  <span>读消息 curl</span>
                  <NButton size="tiny" quaternary @click="copyText(historyMessagesCurl)">复制</NButton>
                </div>
                <pre class="api-docs-code">{{ historyMessagesCurl }}</pre>
              </div>
            </section>
          </NTabPane>

          <NTabPane name="errors" tab="错误与边界">
            <section class="api-docs-section">
              <h3>HTTP 错误</h3>
              <div class="api-docs-table-wrap">
                <table class="api-docs-table">
                  <thead>
                    <tr>
                      <th>状态码</th>
                      <th>常见原因</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr>
                      <td><span class="api-docs-status">401</span></td>
                      <td>缺 Key / 用了 JWT / Key 无效</td>
                    </tr>
                    <tr>
                      <td><span class="api-docs-status">400</span></td>
                      <td>缺字段、非法 End-User、<code>source</code>、已禁用、换 agent、resume 未齐、wait ≤0</td>
                    </tr>
                    <tr>
                      <td><span class="api-docs-status">404</span></td>
                      <td>Agent / 任务 / 会话不存在、跨 Key、source 不一致</td>
                    </tr>
                    <tr>
                      <td><span class="api-docs-status">409</span></td>
                      <td>同会话并发、重复 task_id、跨协议复用 id、非待确认 / 重启后 resume</td>
                    </tr>
                    <tr>
                      <td><span class="api-docs-status">503</span></td>
                      <td>会话历史未启用</td>
                    </tr>
                  </tbody>
                </table>
              </div>

              <h3>流中错误（AG-UI）</h3>
              <ul class="api-docs-list">
                <li>已开流失败：看 <code>RUN_ERROR</code>，通常不再发 <code>RUN_FINISHED</code></li>
                <li>断线：中断本轮并释放锁；部分输出按中断落库；可立即续聊</li>
              </ul>

              <h3>其它边界</h3>
              <ul class="api-docs-list">
                <li>快照在首轮 / 首次提交冻结；之后改定义不影响该会话 / 任务</li>
                <li>任务目录挂持久卷可查终态；Protocol resume 不跨进程重启</li>
                <li>客户端读超时请大于 SSE keepalive 间隔</li>
              </ul>
            </section>
          </NTabPane>
        </NTabs>
      </div>
    </NDrawerContent>
  </NDrawer>
</template>

<style scoped>
.api-docs-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 10px;
  min-width: 0;
  padding-right: 8px;
}

.api-docs-header-title {
  font-size: 16px;
  font-weight: 650;
  color: var(--vc-text-strong);
  letter-spacing: -0.01em;
}

.api-docs-agent-id {
  max-width: 280px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  padding: 2px 8px;
  border-radius: var(--vc-radius-pill);
  background: var(--vc-accent-wash-lg);
  color: var(--vc-accent);
  font-size: 12px;
  font-weight: 600;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
}

.api-docs-body {
  padding-bottom: 8px;
}

.api-docs-banner {
  margin: 0 0 12px;
  padding: 10px 12px;
  border-radius: var(--vc-radius-dense);
  font-size: 13px;
  line-height: 1.5;
}

.api-docs-banner-warn {
  background: rgba(217, 119, 6, 0.1);
  color: #92400e;
}

.api-docs-tabs :deep(.n-tabs-nav) {
  margin-bottom: 4px;
}

.api-docs-section {
  padding-top: 4px;
}

.api-docs-lead {
  margin: 0 0 12px;
  font-size: 13px;
  line-height: 1.6;
  color: var(--vc-text);
}

.api-docs-muted {
  margin: 0 0 12px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--vc-muted);
}

.api-docs-section h3 {
  margin: 18px 0 8px;
  font-size: 13px;
  font-weight: 650;
  color: var(--vc-text-strong);
  letter-spacing: 0.01em;
}

.api-docs-section h3:first-of-type {
  margin-top: 12px;
}

.api-docs-base {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0 0 6px;
  padding: 8px 10px;
  border: 1px solid #e8eaee;
  border-radius: var(--vc-radius-control);
  background: #fafbfc;
}

.api-docs-base-label {
  flex-shrink: 0;
  font-size: 11px;
  font-weight: 650;
  color: var(--vc-muted);
  text-transform: uppercase;
  letter-spacing: 0.04em;
}

.api-docs-base-value {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  color: var(--vc-text-strong);
}

.api-docs-proto-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
  margin: 0 0 10px;
}

.api-docs-proto-card {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin: 0;
  padding: 12px 14px;
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-card);
  background: #fff;
  text-align: left;
  cursor: pointer;
  transition:
    border-color 0.15s ease,
    box-shadow 0.15s ease;
}

.api-docs-proto-card:hover {
  border-color: var(--vc-accent-edge);
  box-shadow: 0 4px 12px rgba(67, 72, 91, 0.06);
}

.api-docs-proto-name {
  font-size: 14px;
  font-weight: 650;
  color: var(--vc-text-strong);
}

.api-docs-proto-card p {
  margin: 0;
  font-size: 12px;
  line-height: 1.45;
  color: var(--vc-muted);
}

.api-docs-proto-card ul {
  margin: 0;
  padding-left: 1.1em;
  font-size: 12px;
  line-height: 1.5;
  color: var(--vc-text);
}

.api-docs-proto-link {
  margin-top: auto;
  padding-top: 4px;
  font-size: 12px;
  font-weight: 600;
  color: var(--vc-accent);
}

.api-docs-endpoint-block {
  margin: 0 0 12px;
  border-radius: var(--vc-radius-control);
  overflow: hidden;
  border: 1px solid #e8eaee;
}

.api-docs-endpoint {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0 0 12px;
  padding: 10px 12px;
  border-radius: var(--vc-radius-control);
  background: #1e2430;
}

.api-docs-endpoint-block .api-docs-endpoint {
  margin: 0;
  border-radius: 0;
}

.api-docs-method {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 42px;
  padding: 2px 6px;
  border-radius: 4px;
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.02em;
  line-height: 1.4;
}

.api-docs-method-post {
  background: rgba(16, 185, 129, 0.18);
  color: #34d399;
}

.api-docs-method-get {
  background: rgba(59, 130, 246, 0.18);
  color: #60a5fa;
}

.api-docs-endpoint .api-docs-path {
  flex: 1;
  min-width: 0;
  overflow-x: auto;
  color: #e8eaed;
  font-size: 12px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  white-space: nowrap;
}

.api-docs-endpoint :deep(.n-button) {
  color: #c4c9d2;
}

.api-docs-meta-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin: 0;
  padding: 8px 12px;
  background: #f7f8fa;
  border-top: 1px solid #e8eaee;
  min-height: 36px;
  box-sizing: border-box;
}

.api-docs-meta-label {
  flex-shrink: 0;
  font-size: 11px;
  font-weight: 650;
  line-height: 18px;
  color: var(--vc-muted);
}

.api-docs-meta-value {
  flex-shrink: 0;
  font-size: 12px;
  line-height: 18px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  color: var(--vc-text-strong);
}

.api-docs-meta-tip {
  margin: 0;
  font-size: 12px;
  line-height: 18px;
  color: var(--vc-muted);
}

.api-docs-meta-tip code {
  font-size: 11px;
}

.api-docs-table-wrap {
  margin: 0 0 12px;
  overflow-x: auto;
  border: 1px solid #e8eaee;
  border-radius: var(--vc-radius-control);
}

.api-docs-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
  line-height: 1.45;
}

.api-docs-table th,
.api-docs-table td {
  padding: 8px 10px;
  vertical-align: top;
  text-align: left;
  border-bottom: 1px solid #f0f1f3;
}

.api-docs-table tr:last-child th,
.api-docs-table tr:last-child td {
  border-bottom: 0;
}

.api-docs-table th {
  background: #f7f8fa;
  font-weight: 650;
  color: var(--vc-muted);
  white-space: nowrap;
}

.api-docs-table td {
  color: var(--vc-text);
}

.api-docs-table code {
  font-size: 11px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  color: var(--vc-text-strong);
}

.api-docs-table .api-docs-method {
  min-width: 36px;
  font-size: 10px;
}

.api-docs-table .api-docs-method-post {
  background: rgba(5, 150, 105, 0.12);
  color: #047857;
}

.api-docs-table .api-docs-method-get {
  background: rgba(37, 99, 235, 0.1);
  color: #1d4ed8;
}

.api-docs-list {
  margin: 0 0 12px;
  padding-left: 1.2em;
  font-size: 13px;
  line-height: 1.55;
  color: var(--vc-text);
}

.api-docs-list code {
  font-size: 12px;
}

.api-docs-callout {
  margin: 0 0 12px;
  padding: 10px 12px;
  border-left: 3px solid var(--vc-accent);
  border-radius: 0 var(--vc-radius-dense) var(--vc-radius-dense) 0;
  background: var(--vc-accent-wash);
  font-size: 12px;
  line-height: 1.55;
  color: var(--vc-text);
}

.api-docs-code-block {
  margin: 0 0 12px;
  border: 1px solid #e8eaee;
  border-radius: var(--vc-radius-control);
  overflow: hidden;
  background: #f7f8fa;
}

.api-docs-code-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 6px 10px;
  border-bottom: 1px solid #e8eaee;
  background: #fff;
  font-size: 12px;
  font-weight: 600;
  color: var(--vc-muted);
}

.api-docs-code {
  margin: 0;
  padding: 12px;
  font-size: 12px;
  line-height: 1.5;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  color: #2d3340;
  white-space: pre-wrap;
  word-break: break-word;
  overflow-x: auto;
}

.api-docs-status {
  display: inline-flex;
  min-width: 2.2em;
  justify-content: center;
  padding: 1px 6px;
  border-radius: 4px;
  background: #f3f4f6;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-weight: 700;
  font-size: 12px;
  color: var(--vc-text-strong);
}

@media (max-width: 640px) {
  .api-docs-proto-grid {
    grid-template-columns: 1fr;
  }
}
</style>
