<script setup lang="ts">
import { createApiKey, deleteApiKey, getApiKey, listApiKeys, type ApiKeyItem } from '@/api/apiKeys'
import type { OverrideCell, ProjectMatrixRow } from '@/api/projects'
import DashboardPage from '@/components/DashboardPage.vue'
import DashboardPanel from '@/components/DashboardPanel.vue'
import { copyTextSync } from '@/utils/copyText'
import { Plus } from '@vicons/tabler'
import {
  NButton,
  NDataTable,
  NIcon,
  NForm,
  NFormItem,
  NInput,
  NInputGroup,
  NModal,
  NText,
  useDialog,
  useMessage,
  type DataTableColumns,
} from 'naive-ui'
import { h, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'

const message = useMessage()
const route = useRoute()
const router = useRouter()
const dialog = useDialog()

const items = ref<ApiKeyItem[]>([])
const loading = ref(false)
const createOpen = ref(false)
const createName = ref('')
const creating = ref(false)

const usageOpen = ref(false)
const usageLoading = ref(false)
const usageRow = ref<ApiKeyItem | null>(null)
const usagePlainKey = ref('')
const usageApiBaseUrl = ref('')
const usageResources = ref<ProjectMatrixRow | null>(null)

const MODEL_KEYS = ['default', 'vision', 'embedding', 'rerank', 'ocr'] as const

function overrideOf(row: ProjectMatrixRow | null, key: string): OverrideCell | null {
  if (row == null) {
    return null
  }
  return (row.models as unknown as Record<string, OverrideCell | null>)[key] ?? null
}

function resourceNames(items: Array<{ name: string }>): string {
  if (items.length === 0) {
    return '—'
  }
  return items.map((item) => item.name).join('、')
}

const columns: DataTableColumns<ApiKeyItem> = [
  { title: '项目', key: 'name', ellipsis: { tooltip: true } },
  { title: '前缀', key: 'keyPrefix', ellipsis: { tooltip: true } },
  {
    title: '创建时间',
    key: 'createdAt',
    render(row) {
      if (!row.createdAt) {
        return '—'
      }
      try {
        return new Date(row.createdAt).toLocaleString()
      } catch {
        return row.createdAt
      }
    },
  },
  {
    title: '操作',
    key: 'actions',
    render(row) {
      return h('div', { class: 'row-actions' }, [
        h(
          'button',
          {
            type: 'button',
            class: 'row-act row-act-default',
            onClick: () => {
              void openUsage(row)
            },
          },
          '查看',
        ),
        h(
          'button',
          {
            type: 'button',
            class: 'row-act row-act-default',
            onClick: () => {
              void router.push({ name: 'usage', query: { apiKeyName: row.name } })
            },
          },
          '查看用量',
        ),
        h(
          'button',
          {
            type: 'button',
            class: 'row-act row-act-danger',
            onClick: () => {
              void confirmDelete(row)
            },
          },
          '删除',
        ),
      ])
    },
  },
]

async function load(): Promise<void> {
  loading.value = true
  try {
    items.value = await listApiKeys()
  } catch (err) {
    message.error(err instanceof Error ? err.message : '加载 API Keys 失败')
  } finally {
    loading.value = false
  }
}

function openCreate(): void {
  createName.value = ''
  createOpen.value = true
}

async function openUsage(row: ApiKeyItem): Promise<void> {
  usageRow.value = row
  usagePlainKey.value = ''
  usageApiBaseUrl.value = ''
  usageResources.value = null
  usageOpen.value = true
  usageLoading.value = true
  try {
    const detail = await getApiKey(row.id)
    usagePlainKey.value = detail.plainKey ?? ''
    usageApiBaseUrl.value = detail.apiBaseUrl ?? ''
    usageResources.value = detail.resources ?? null
  } catch (err) {
    message.error(err instanceof Error ? err.message : '加载密钥失败')
  } finally {
    usageLoading.value = false
  }
}

async function onCreate(): Promise<void> {
  if (creating.value) {
    return
  }
  const name = createName.value.trim()
  if (name === '') {
    message.warning('请输入项目名称')
    return
  }
  creating.value = true
  try {
    const created = await createApiKey(name)
    createOpen.value = false
    await load()
    message.success('已创建')
    await openUsage(created)
  } catch (err) {
    message.error(err instanceof Error ? err.message : '创建失败')
  } finally {
    creating.value = false
  }
}

async function confirmDelete(row: ApiKeyItem): Promise<void> {
  // 先取详情按类报数将被级联清除的覆盖与标注；详情失败不阻塞删除确认
  let summary = ''
  try {
    const detail = await getApiKey(row.id)
    const resources = detail.resources
    if (resources != null) {
      const chatOverrides = ['default', 'vision']
        .filter((key) => overrideOf(resources, key) != null).length
      const inferenceOverrides = ['embedding', 'rerank', 'ocr']
        .filter((key) => overrideOf(resources, key) != null).length
      const parts: string[] = []
      if (chatOverrides > 0) {
        parts.push(`对话模型覆盖 ${chatOverrides} 项`)
      }
      if (inferenceOverrides > 0) {
        parts.push(`inference 覆盖 ${inferenceOverrides} 项`)
      }
      if (resources.knowledge.length > 0) {
        parts.push(`知识标注 ${resources.knowledge.length} 条`)
      }
      if (resources.mcp.length > 0) {
        parts.push(`MCP 标注 ${resources.mcp.length} 条`)
      }
      summary = parts.length > 0 ? `将同时清除：${parts.join(' · ')}。` : ''
    }
  } catch {
    // 详情拿不到时走基础确认文案
  }
  dialog.warning({
    title: '删除 API Key',
    content: `确定删除「${row.name}」？删除后使用该 Key 的调用将立即失败。${summary}`,
    positiveText: '删除',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        await deleteApiKey(row.id)
        message.success('已删除')
        await load()
      } catch (err) {
        message.error(err instanceof Error ? err.message : '删除失败')
      }
    },
  })
}

function copyField(label: string, value: string): void {
  if (value === '') {
    message.warning(`暂无${label}可复制`)
    return
  }
  // 内网 HTTP：必须在 click 同步栈内 copyTextSync，禁止先走 async
  if (!window.isSecureContext) {
    if (copyTextSync(value)) {
      message.success(`已复制${label}`)
    } else {
      message.error('复制失败，请手动选中文本复制')
    }
    return
  }
  void navigator.clipboard.writeText(value).then(
    () => {
      message.success(`已复制${label}`)
    },
    () => {
      if (copyTextSync(value)) {
        message.success(`已复制${label}`)
      } else {
        message.error('复制失败，请手动选中文本复制')
      }
    },
  )
}

function copyUsageApiBaseUrl(): void {
  copyField('URL Base', usageApiBaseUrl.value)
}

function copyUsagePlainKey(): void {
  copyField('API Key', usagePlainKey.value)
}

const PUBLIC_RAG_ENDPOINTS = [
  'GET /api/v1/public/rag/corpora',
  'POST /api/v1/public/rag/search',
] as const

function copyPublicRagEndpoints(): void {
  copyField('检索 API 端点', PUBLIC_RAG_ENDPOINTS.join('\n'))
}

onMounted(async () => {
  await load()
  // 从项目矩阵跳转而来：自动打开对应 Key 的详情
  const keyId = route.query.key
  if (typeof keyId === 'string' && keyId !== '') {
    const row = items.value.find((item) => item.id === keyId)
    if (row != null) {
      void openUsage(row)
    }
  }
})
</script>

<template>
  <DashboardPage
    title="API Keys"
    description="为接入项目签发访问凭证，用于拉取配置、调用模型网关及检索内置知识库。"
  >
    <template #actions>
      <NButton type="primary" @click="openCreate">
        <template #icon><NIcon :component="Plus" /></template>
        新建项目 Key
      </NButton>
    </template>

    <DashboardPanel title="密钥列表" :padded="false">
      <NDataTable
        :columns="columns"
        :data="items"
        :loading="loading"
        :bordered="false"
      />
    </DashboardPanel>

    <NModal
      v-model:show="createOpen"
      preset="card"
      title="新建项目 Key"
      style="width: 560px; max-width: 92vw"
    >
      <NForm label-placement="left" label-width="100">
        <NFormItem label="项目名称">
          <NInput
            v-model:value="createName"
            placeholder="例如 my-app"
            @keyup.enter="onCreate"
          />
        </NFormItem>
      </NForm>
      <template #footer>
        <div class="modal-footer">
          <NButton @click="createOpen = false">取消</NButton>
          <NButton type="primary" :loading="creating" @click="onCreate">创建</NButton>
        </div>
      </template>
    </NModal>

    <NModal
      v-model:show="usageOpen"
      preset="card"
      :title="usageRow ? `使用方式 · ${usageRow.name}` : '使用方式'"
      style="width: 560px; max-width: 92vw"
    >
      <div class="usage">
        <section class="usage-field">
          <div class="usage-field-head">
            <span class="usage-label">URL Base</span>
            <NText depth="3" class="usage-hint">配置到业务系统的 API Base</NText>
          </div>
          <NInputGroup>
            <NInput
              :value="usageApiBaseUrl"
              readonly
              :placeholder="usageLoading ? '加载中…' : ''"
              class="mono"
            />
            <NButton
              :disabled="usageApiBaseUrl === '' || usageLoading"
              @click.stop="copyUsageApiBaseUrl"
            >
              复制
            </NButton>
          </NInputGroup>
        </section>

        <section class="usage-field">
          <div class="usage-field-head">
            <span class="usage-label">API Key</span>
            <NText
              v-if="!usageLoading && usagePlainKey === ''"
              depth="3"
              class="usage-hint"
            >
              未能加载完整密钥，请稍后重试或重建
            </NText>
          </div>
          <NInputGroup>
            <NInput
              :value="usagePlainKey"
              readonly
              :placeholder="usageLoading ? '加载中…' : '暂无完整密钥'"
              :loading="usageLoading"
              class="mono"
            />
            <NButton
              :disabled="usagePlainKey === '' || usageLoading"
              @click.stop="copyUsagePlainKey"
            >
              复制
            </NButton>
          </NInputGroup>
        </section>

        <section class="usage-field">
          <div class="usage-field-head">
            <span class="usage-label">内置知识库检索 API</span>
            <NText depth="3" class="usage-hint">
              请求头带 <code>Authorization: Bearer &lt;API Key&gt;</code>；仅开放已启用的自定义场景库（MANAGED），不含内置 rule / manual，控制台登录 JWT 不可用
            </NText>
          </div>
          <div class="resources-block">
            <div v-for="endpoint in PUBLIC_RAG_ENDPOINTS" :key="endpoint" class="resources-row">
              <span class="resources-value endpoint-line">{{ endpoint }}</span>
            </div>
          </div>
          <div>
            <NButton size="small" @click.stop="copyPublicRagEndpoints">复制端点</NButton>
          </div>
        </section>

        <section v-if="usageResources != null || !usageLoading" class="usage-field">
          <div class="usage-field-head">
            <span class="usage-label">关联资源</span>
            <NText depth="3" class="usage-hint">与总览矩阵同源；删除 Key 时将被级联清除</NText>
          </div>
          <div class="resources-block">
            <div class="resources-row">
              <span class="resources-key">模型解析</span>
              <div class="resources-value model-list">
                <div
                  v-for="key in MODEL_KEYS"
                  :key="key"
                  class="model-line"
                  :class="{ 'model-line-default': overrideOf(usageResources, key) == null }"
                >
                  <span class="model-key">{{ key }}</span>
                  <template v-if="overrideOf(usageResources, key) != null">
                    <span class="model-target">
                      → {{ overrideOf(usageResources, key)?.label || overrideOf(usageResources, key)?.value }}
                    </span>
                    <em
                      v-if="overrideOf(usageResources, key)?.usable === false"
                      class="override-broken"
                    >已失效</em>
                  </template>
                  <span v-else class="model-default">默认</span>
                </div>
              </div>
            </div>
            <div class="resources-row">
              <span class="resources-key">知识</span>
              <span class="resources-value">{{ resourceNames(usageResources?.knowledge ?? []) }}</span>
            </div>
            <div class="resources-row">
              <span class="resources-key">MCP</span>
              <span class="resources-value">{{ resourceNames(usageResources?.mcp ?? []) }}</span>
            </div>
            <div class="resources-row">
              <span class="resources-key">评测</span>
              <span class="resources-value">{{ resourceNames(usageResources?.evaluation ?? []) }}</span>
            </div>
          </div>
        </section>
      </div>
      <template #footer>
        <div class="modal-footer">
          <NButton type="primary" @click="usageOpen = false">关闭</NButton>
        </div>
      </template>
    </NModal>
  </DashboardPage>
</template>

<style scoped>
.modal-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
.usage {
  display: flex;
  flex-direction: column;
  gap: 18px;
  padding: 2px 0 4px;
}
.usage-field {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.usage-field-head {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.usage-label {
  font-size: 13px;
  font-weight: 600;
  color: var(--vc-text-strong);
  letter-spacing: 0.01em;
}
.usage-hint {
  font-size: 12px;
  line-height: 1.5;
}
.mono :deep(input) {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 13px;
  line-height: 1.5;
}

.resources-block {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 10px 12px;
  border: 1px solid #eef0f3;
  border-radius: var(--vc-radius-control);
  background: #fafbfc;
}
.resources-row {
  display: flex;
  gap: 10px;
  align-items: flex-start;
  font-size: 12px;
  line-height: 1.6;
}
.resources-key {
  flex-shrink: 0;
  width: 96px;
  color: #8b909a;
  font-weight: 600;
}
.resources-value {
  min-width: 0;
  color: var(--vc-text-strong);
  word-break: break-all;
}
.endpoint-line {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 13px;
}
.usage-hint code {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
}
.model-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.model-line {
  display: flex;
  align-items: center;
  gap: 6px;
  white-space: nowrap;
}
.model-key {
  min-width: 72px;
  font-weight: 600;
}
.model-target {
  font-weight: 600;
}
.model-default,
.model-line-default .model-key {
  color: #a0a5ae;
  font-weight: 400;
}
.override-broken {
  font-style: normal;
  color: #d03050;
}
</style>
