<script setup lang="ts">
import DashboardPage from '@/components/DashboardPage.vue'
import DashboardPanel from '@/components/DashboardPanel.vue'
import UsageRankBarList from '@/components/UsageRankBarList.vue'
import UsageTrendChart from '@/components/UsageTrendChart.vue'
import {
  fetchAgentRuns,
  fetchGatewayLogs,
  fetchUsageSummary,
  formatToken,
  type AgentRunAuditItem,
  type GatewayUsageLogItem,
  type UsageKpi,
  type UsageSummary,
} from '@/api/usage'
import { useAuthStore } from '@/stores/auth'
import { Api, ChartBar, CircleCheck, Clock, Coin, Robot } from '@vicons/tabler'
import {
  NButton,
  NEmpty,
  NIcon,
  NInput,
  NPagination,
  NSelect,
  NSpin,
  NTabPane,
  NTabs,
  NTag,
} from 'naive-ui'
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'

const RANGE_24H = '24h'
const RANGE_7D = '7d'
const RANGE_30D = '30d'
const RANGE_CUSTOM = 'custom'
const PAGE_SIZE = 20
const GATEWAY_ENDPOINTS = [
  { label: '全部端点', value: '' },
  { label: 'chat', value: 'chat' },
  { label: 'embeddings', value: 'embeddings' },
  { label: 'rerank', value: 'rerank' },
  { label: 'ocr', value: 'ocr' },
]

const auth = useAuthStore()
const route = useRoute()
const isAdmin = computed(() => auth.isAdminOrAbove)

const rangePreset = ref(RANGE_7D)
const customFrom = ref('')
const customTo = ref('')
const activeTab = ref<'gateway' | 'agent'>('gateway')
const loading = ref(false)
const summary = ref<UsageSummary | null>(null)
const gatewayItems = ref<GatewayUsageLogItem[]>([])
const agentItems = ref<AgentRunAuditItem[]>([])
const gatewayTotal = ref(0)
const agentTotal = ref(0)
const gatewayPage = ref(1)
const agentPage = ref(1)
const apiKeyName = ref('')
const requestedAlias = ref('')
const endpoint = ref('')
const gatewayStatus = ref('')
const agentSource = ref('')
const agentId = ref('')
const agentUserId = ref('')
const agentStatus = ref('')

function rangeBounds(): { from: string; to: string } {
  const to = new Date()
  const from = new Date(to.getTime())
  if (rangePreset.value === RANGE_24H) {
    from.setTime(to.getTime() - 24 * 60 * 60 * 1000)
  } else if (rangePreset.value === RANGE_30D) {
    from.setDate(from.getDate() - 30)
  } else if (rangePreset.value === RANGE_CUSTOM && customFrom.value !== '' && customTo.value !== '') {
    return { from: new Date(customFrom.value).toISOString(), to: new Date(customTo.value).toISOString() }
  } else {
    from.setDate(from.getDate() - 7)
  }
  return { from: from.toISOString(), to: to.toISOString() }
}

async function loadSummary(): Promise<void> {
  const bounds = rangeBounds()
  summary.value = await fetchUsageSummary(bounds)
}

async function loadGateway(): Promise<void> {
  if (!isAdmin.value) {
    gatewayItems.value = []
    gatewayTotal.value = 0
    return
  }
  const bounds = rangeBounds()
  const page = await fetchGatewayLogs({
    ...bounds,
    page: gatewayPage.value,
    pageSize: PAGE_SIZE,
    apiKeyName: apiKeyName.value === '' ? undefined : apiKeyName.value,
    requestedAlias: requestedAlias.value === '' ? undefined : requestedAlias.value,
    endpoint: endpoint.value === '' ? undefined : endpoint.value,
    status: gatewayStatus.value === '' ? undefined : gatewayStatus.value,
  })
  gatewayItems.value = page.items
  gatewayTotal.value = page.total
}

async function loadAgent(): Promise<void> {
  const bounds = rangeBounds()
  const page = await fetchAgentRuns({
    ...bounds,
    page: agentPage.value,
    pageSize: PAGE_SIZE,
    source: agentSource.value === '' ? undefined : agentSource.value,
    agentId: agentId.value === '' ? undefined : agentId.value,
    userId: isAdmin.value && agentUserId.value !== '' ? agentUserId.value : undefined,
    status: agentStatus.value === '' ? undefined : agentStatus.value,
  })
  agentItems.value = page.items
  agentTotal.value = page.total
}

async function reload(): Promise<void> {
  loading.value = true
  try {
    await loadSummary()
    if (isAdmin.value && activeTab.value === 'gateway') {
      await loadGateway()
    } else {
      await loadAgent()
    }
  } finally {
    loading.value = false
  }
}

function applyRouteQuery(): void {
  const queryKey = route.query.apiKeyName
  if (typeof queryKey === 'string' && queryKey !== '' && isAdmin.value) {
    apiKeyName.value = queryKey
    activeTab.value = 'gateway'
  } else if (!isAdmin.value) {
    activeTab.value = 'agent'
  }
}

onMounted(() => {
  applyRouteQuery()
  void reload()
})

watch(
  () => route.query.apiKeyName,
  () => {
    applyRouteQuery()
    void reload()
  },
)

function successRateText(rate: number | null | undefined): string {
  if (rate == null) {
    return '—'
  }
  return `${Math.round(rate * 1000) / 10}%`
}

function displayText(value: string | null | undefined): string {
  if (value == null || value === '') {
    return '—'
  }
  return value
}

function latencyText(value: number | null | undefined): string {
  if (value == null) {
    return '—'
  }
  return `${Math.round(value)} ms`
}

function kpiSuccessCount(kpi: UsageKpi | null | undefined): string {
  if (kpi == null || kpi.successRate == null) {
    return '—'
  }
  return String(Math.round(kpi.total * kpi.successRate))
}

function kpiFailCount(kpi: UsageKpi | null | undefined): string {
  if (kpi == null || kpi.successRate == null) {
    return '—'
  }
  return String(Math.max(0, kpi.total - Math.round(kpi.total * kpi.successRate)))
}

function statusTagType(status: string | null | undefined): 'success' | 'error' | 'default' {
  if (status === 'SUCCESS' || status === 'COMPLETED') {
    return 'success'
  }
  if (status === 'FAILED') {
    return 'error'
  }
  return 'default'
}

const activeKpi = computed(() => (isAdmin.value ? summary.value?.gateway : summary.value?.agent))
const gatewayKeyRanks = computed(() => summary.value?.rankings.apiKeys ?? [])
const gatewayAliasRanks = computed(() => summary.value?.rankings.aliases ?? [])
const agentDefRanks = computed(() => summary.value?.rankings.agents ?? [])
const agentUserRanks = computed(() => summary.value?.rankings.users ?? [])
</script>

<template>
  <DashboardPage title="用量统计" description="查看网关调用与 Agent Run 元数据。不展示密钥原文与对话正文。">
    <template #actions>
      <NButton secondary :loading="loading" @click="reload">刷新</NButton>
    </template>

    <div class="usage-toolbar">
      <NButton :type="rangePreset === RANGE_24H ? 'primary' : 'default'" @click="rangePreset = RANGE_24H; reload()">
        近 24 小时
      </NButton>
      <NButton :type="rangePreset === RANGE_7D ? 'primary' : 'default'" @click="rangePreset = RANGE_7D; reload()">
        近 7 天
      </NButton>
      <NButton :type="rangePreset === RANGE_30D ? 'primary' : 'default'" @click="rangePreset = RANGE_30D; reload()">
        近 30 天
      </NButton>
      <NButton :type="rangePreset === RANGE_CUSTOM ? 'primary' : 'default'" @click="rangePreset = RANGE_CUSTOM">
        自定义
      </NButton>
      <template v-if="rangePreset === RANGE_CUSTOM">
        <input v-model="customFrom" type="datetime-local" class="usage-date" />
        <input v-model="customTo" type="datetime-local" class="usage-date" />
        <NButton @click="reload">应用</NButton>
      </template>
    </div>

    <NSpin :show="loading">
      <div class="kpi-grid">
        <div v-if="isAdmin" class="kpi-card">
          <div class="kpi-top">
            <div class="kpi-label">网关调用</div>
            <NIcon :component="Api" :size="18" class="kpi-icon" />
          </div>
          <div class="kpi-value">{{ summary?.gateway?.total ?? '—' }}</div>
          <div class="kpi-sub">成功 {{ kpiSuccessCount(summary?.gateway) }} · 失败 {{ kpiFailCount(summary?.gateway) }}</div>
        </div>
        <div class="kpi-card">
          <div class="kpi-top">
            <div class="kpi-label">Agent Run</div>
            <NIcon :component="Robot" :size="18" class="kpi-icon" />
          </div>
          <div class="kpi-value">{{ summary?.agent?.total ?? '—' }}</div>
          <div class="kpi-sub">成功 {{ kpiSuccessCount(summary?.agent) }} · 失败 {{ kpiFailCount(summary?.agent) }}</div>
        </div>
        <div class="kpi-card">
          <div class="kpi-top">
            <div class="kpi-label">成功率</div>
            <NIcon :component="CircleCheck" :size="18" class="kpi-icon" />
          </div>
          <div class="kpi-value">{{ successRateText(activeKpi?.successRate) }}</div>
          <div class="kpi-sub">平均耗时 {{ latencyText(activeKpi?.avgLatencyMs) }}</div>
        </div>
        <div class="kpi-card">
          <div class="kpi-top">
            <div class="kpi-label">总 Token</div>
            <NIcon :component="Coin" :size="18" class="kpi-icon" />
          </div>
          <div class="kpi-value">{{ formatToken(activeKpi?.totalTokens) }}</div>
          <div class="kpi-sub">
            <NIcon :component="Clock" :size="12" />
            平均耗时 {{ latencyText(activeKpi?.avgLatencyMs) }}
          </div>
        </div>
      </div>

      <DashboardPanel title="按天趋势">
        <template #extra>
          <NIcon :component="ChartBar" :size="16" class="kpi-icon" />
        </template>
        <UsageTrendChart :points="summary?.trend ?? []" :show-gateway="isAdmin" />
      </DashboardPanel>

      <NTabs v-if="isAdmin" v-model:value="activeTab" type="line" @update:value="reload">
        <NTabPane name="gateway" tab="模型网关" display-directive="show">
          <div class="rank-grid">
            <DashboardPanel title="按项目（API Key）">
              <UsageRankBarList :items="gatewayKeyRanks" />
            </DashboardPanel>
            <DashboardPanel title="按模型别名 / 实际模型">
              <UsageRankBarList :items="gatewayAliasRanks" />
            </DashboardPanel>
          </div>
          <div class="usage-filters">
            <NInput v-model:value="apiKeyName" class="filter-control" placeholder="项目 Key" clearable />
            <NInput v-model:value="requestedAlias" class="filter-control" placeholder="别名" clearable />
            <NSelect v-model:value="endpoint" class="filter-control" :options="GATEWAY_ENDPOINTS" />
            <NInput v-model:value="gatewayStatus" class="filter-control" placeholder="状态 SUCCESS/FAILED" clearable />
            <NButton @click="gatewayPage = 1; loadGateway()">筛选</NButton>
          </div>
          <table class="usage-table">
            <thead>
              <tr>
                <th>时间</th>
                <th>项目</th>
                <th>端点</th>
                <th>别名</th>
                <th>状态</th>
                <th>Token</th>
                <th>耗时</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="row in gatewayItems" :key="row.requestId ?? row.id ?? ''">
                <td>{{ row.createdAt ?? '—' }}</td>
                <td>{{ row.apiKeyName ?? '—' }}</td>
                <td><span class="pill">{{ displayText(row.endpoint) }}</span></td>
                <td>{{ row.requestedAlias ?? '—' }}</td>
                <td>
                  <NTag size="small" :type="statusTagType(row.status)" :bordered="false">
                    {{ displayText(row.status) }}
                  </NTag>
                </td>
                <td class="tabular">{{ formatToken(row.totalTokens) }}</td>
                <td class="tabular">{{ latencyText(row.latencyMs) }}</td>
              </tr>
            </tbody>
          </table>
          <NEmpty v-if="gatewayItems.length === 0" description="暂无网关用量" size="small" />
          <div class="usage-page">
            <span>共 {{ gatewayTotal }} 条</span>
            <NPagination
              v-model:page="gatewayPage"
              :page-size="PAGE_SIZE"
              :item-count="gatewayTotal"
              @update:page="loadGateway"
            />
          </div>
        </NTabPane>
        <NTabPane name="agent" tab="Agent 运行" display-directive="show">
          <div class="rank-grid">
            <DashboardPanel title="按 Agent 定义">
              <UsageRankBarList :items="agentDefRanks" />
            </DashboardPanel>
            <DashboardPanel title="按用户 / 业务身份">
              <UsageRankBarList :items="agentUserRanks" />
            </DashboardPanel>
          </div>
          <div class="usage-filters">
            <NInput v-model:value="agentId" class="filter-control" placeholder="Agent" clearable />
            <NInput v-model:value="agentSource" class="filter-control" placeholder="来源" clearable />
            <NInput v-model:value="agentUserId" class="filter-control" placeholder="用户" clearable />
            <NInput v-model:value="agentStatus" class="filter-control" placeholder="状态" clearable />
            <NButton @click="agentPage = 1; loadAgent()">筛选</NButton>
          </div>
          <table class="usage-table">
            <thead>
              <tr>
                <th>开始</th>
                <th>来源</th>
                <th>Agent</th>
                <th>用户</th>
                <th>状态</th>
                <th>错误码</th>
                <th>工具</th>
                <th>Token</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="row in agentItems" :key="row.runId ?? row.id ?? ''">
                <td>{{ row.startedAt ?? '—' }}</td>
                <td><span class="pill">{{ displayText(row.source) }}</span></td>
                <td>{{ row.agentName ?? row.agentId ?? '—' }}</td>
                <td>{{ row.userId ?? row.endUserId ?? '—' }}</td>
                <td>
                  <NTag size="small" :type="statusTagType(row.status)" :bordered="false">
                    {{ displayText(row.status) }}
                  </NTag>
                </td>
                <td>
                  <code class="code-badge">{{ displayText(row.errorCode) }}</code>
                </td>
                <td class="tabular">{{ row.toolCallCount ?? 0 }}</td>
                <td class="tabular">{{ formatToken(row.totalTokens) }}</td>
              </tr>
            </tbody>
          </table>
          <NEmpty v-if="agentItems.length === 0" description="暂无 Agent 审计" size="small" />
          <div class="usage-page">
            <span>共 {{ agentTotal }} 条</span>
            <NPagination
              v-model:page="agentPage"
              :page-size="PAGE_SIZE"
              :item-count="agentTotal"
              @update:page="loadAgent"
            />
          </div>
        </NTabPane>
      </NTabs>

      <template v-else>
        <DashboardPanel title="按 Agent 定义">
          <UsageRankBarList :items="agentDefRanks" />
        </DashboardPanel>
        <DashboardPanel title="我的 Agent 运行">
          <table class="usage-table">
            <thead>
              <tr>
                <th>开始</th>
                <th>Agent</th>
                <th>状态</th>
                <th>错误码</th>
                <th>工具</th>
                <th>Token</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="row in agentItems" :key="row.runId ?? row.id ?? ''">
                <td>{{ row.startedAt ?? '—' }}</td>
                <td>{{ row.agentName ?? row.agentId ?? '—' }}</td>
                <td>
                  <NTag size="small" :type="statusTagType(row.status)" :bordered="false">
                    {{ displayText(row.status) }}
                  </NTag>
                </td>
                <td>
                  <code class="code-badge">{{ displayText(row.errorCode) }}</code>
                </td>
                <td class="tabular">{{ row.toolCallCount ?? 0 }}</td>
                <td class="tabular">{{ formatToken(row.totalTokens) }}</td>
              </tr>
            </tbody>
          </table>
          <NEmpty v-if="agentItems.length === 0" description="暂无个人 Agent 审计" size="small" />
          <div class="usage-page">
            <span>共 {{ agentTotal }} 条</span>
            <NPagination
              v-model:page="agentPage"
              :page-size="PAGE_SIZE"
              :item-count="agentTotal"
              @update:page="loadAgent"
            />
          </div>
        </DashboardPanel>
      </template>
    </NSpin>
  </DashboardPage>
</template>

<style scoped>
.usage-toolbar,
.usage-filters {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 16px;
}
.filter-control {
  width: 168px;
}
.usage-date {
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  padding: 4px 8px;
}
.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 16px;
}
.kpi-card {
  background: #fff;
  border: 1px solid #eef0f3;
  border-radius: 12px;
  padding: 16px;
}
.kpi-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.kpi-label {
  font-size: 12px;
  color: #6b7280;
}
.kpi-icon {
  color: #9ca3af;
}
.kpi-value {
  margin-top: 6px;
  font-size: 22px;
  font-weight: 650;
  font-variant-numeric: tabular-nums;
}
.kpi-sub {
  margin-top: 6px;
  font-size: 12px;
  color: #8b909a;
  display: flex;
  align-items: center;
  gap: 4px;
  font-variant-numeric: tabular-nums;
}
.usage-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}
.usage-table th,
.usage-table td {
  text-align: left;
  padding: 8px 10px;
  border-bottom: 1px solid #eef0f3;
}
.tabular {
  font-variant-numeric: tabular-nums;
}
.pill {
  display: inline-flex;
  align-items: center;
  padding: 1px 8px;
  border-radius: 999px;
  background: #f3f4f6;
  color: #4b5563;
  font-size: 12px;
}
.code-badge {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 12px;
  background: #f8fafc;
  border: 1px solid #e5e7eb;
  border-radius: 6px;
  padding: 1px 6px;
}
.usage-page {
  margin-top: 12px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  font-size: 12px;
  color: #6b7280;
}
.rank-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 16px;
}
@media (max-width: 960px) {
  .kpi-grid,
  .rank-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 640px) {
  .kpi-grid,
  .rank-grid {
    grid-template-columns: 1fr;
  }
  .filter-control {
    width: 100%;
  }
}
</style>
