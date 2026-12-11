<script setup lang="ts">
import type { LlmProviderItem } from '@/api/providers'
import DashboardPanel from '@/components/DashboardPanel.vue'
import {
  builtinProviderIcon,
  isBuiltinProvider,
  providerInitial,
} from '@/constants/providerIcons'
import type { LlmModel } from '@/types/admin'
import { formatProbeAt, renderProbeStatusCell } from '@/utils/probeDisplay'
import { multimodalYesNo } from '@/utils/systemModelLabels'
import { NButton, NDataTable, NEmpty, NSpin, NTag, type DataTableColumns } from 'naive-ui'
import { computed, h } from 'vue'

const props = withDefaults(
  defineProps<{
    providers: LlmProviderItem[]
    models: LlmModel[]
    loading: boolean
    expandedIds: string[]
    /** 非 superadmin：隐藏供应商/模型写与点测入口 */
    readonly?: boolean
  }>(),
  { readonly: false },
)

const emit = defineEmits<{
  'update:expandedIds': [ids: string[]]
  'create-provider': []
  'edit-provider': [provider: LlmProviderItem]
  'delete-provider': [providerId: string]
  'create-model': [providerId: string]
  'edit-model': [model: LlmModel]
  'test-model': [model: LlmModel]
  'delete-model': [model: LlmModel]
}>()

interface ProviderRow {
  provider: LlmProviderItem
  icon: string | null
}

interface ProviderSection {
  key: 'builtin' | 'custom'
  title: string
  rows: ProviderRow[]
  builtin: boolean
  showEmpty: boolean
}

function toRows(list: LlmProviderItem[]): ProviderRow[] {
  return list.map((provider) => ({
    provider,
    icon: builtinProviderIcon(provider.templateId),
  }))
}

const sections = computed((): ProviderSection[] => {
  const builtin = props.providers.filter((p) => isBuiltinProvider(p.templateId))
  const custom = props.providers.filter((p) => !isBuiltinProvider(p.templateId))
  const result: ProviderSection[] = []
  if (builtin.length > 0) {
    result.push({
      key: 'builtin',
      title: '内置供应商',
      rows: toRows(builtin),
      builtin: true,
      showEmpty: false,
    })
  }
  result.push({
    key: 'custom',
    title: '自定义供应商',
    rows: toRows(custom),
    builtin: false,
    showEmpty: true,
  })
  return result
})

const modelsByProviderId = computed(() => {
  const grouped: Record<string, LlmModel[]> = {}
  for (const model of props.models) {
    const providerId = model.providerId
    if (providerId == null || providerId === '') {
      continue
    }
    const bucket = grouped[providerId]
    if (bucket == null) {
      grouped[providerId] = [model]
      continue
    }
    bucket.push(model)
  }
  return grouped
})

function modelsForProvider(providerId: string): LlmModel[] {
  return modelsByProviderId.value[providerId] ?? []
}

function isExpanded(providerId: string): boolean {
  return props.expandedIds.includes(providerId)
}

function toggleProvider(providerId: string): void {
  const nextIds = [...props.expandedIds]
  const index = nextIds.indexOf(providerId)
  if (index >= 0) {
    nextIds.splice(index, 1)
  } else {
    nextIds.push(providerId)
  }
  emit('update:expandedIds', nextIds)
}

function keyStatus(provider: LlmProviderItem): string {
  return provider.apiKey != null && provider.apiKey !== '' ? '已配置' : '未配置'
}

const columns: DataTableColumns<LlmModel> = [
  { title: '名称', key: 'name', ellipsis: { tooltip: true } },
  { title: '类型', key: 'modelType', width: 100 },
  { title: 'Model', key: 'model', ellipsis: { tooltip: true } },
  {
    title: '多模态',
    key: 'vision',
    width: 90,
    render: (row) => multimodalYesNo(row.vision === true),
  },
  {
    title: '状态',
    key: 'enabled',
    width: 90,
    render: (row) =>
      h(
        NTag,
        {
          size: 'small',
          type: row.enabled === false ? 'default' : 'success',
          bordered: false,
        },
        { default: () => (row.enabled === false ? '已停用' : '已启用') },
      ),
  },
  {
    title: '探活',
    key: 'probeStatus',
    width: 100,
    render: (row) =>
      renderProbeStatusCell({
        probeStatus: row.probeStatus,
        probeMessage: row.probeMessage,
        lastProbeAt: row.lastProbeAt,
        lastOkAt: row.lastOkAt,
      }),
  },
  {
    title: '上次探测',
    key: 'lastProbeAt',
    width: 160,
    render: (row) => formatProbeAt(row.lastProbeAt),
  },
  {
    title: '操作',
    key: 'actions',
    width: 230,
    render: (row) =>
      props.readonly
        ? h('span', '—')
        : h('div', { class: 'row-actions' }, [
            h(
              'button',
              {
                type: 'button',
                class: 'row-act row-act-default',
                onClick: () => emit('edit-model', row),
              },
              '编辑',
            ),
            h(
              'button',
              {
                type: 'button',
                class: 'row-act row-act-default',
                onClick: () => emit('test-model', row),
              },
              '测试',
            ),
            h(
              'button',
              {
                type: 'button',
                class: 'row-act row-act-danger',
                onClick: () => emit('delete-model', row),
              },
              '删除',
            ),
          ]),
  },
]
</script>

<template>
  <DashboardPanel title="供应商与模型" :padded="false">
    <NSpin :show="loading">
      <NEmpty
        v-if="!loading && providers.length === 0"
        description="暂无供应商，请先添加供应商"
      >
        <template #extra>
          <NButton v-if="!readonly" type="primary" @click="emit('create-provider')">
            添加供应商
          </NButton>
        </template>
      </NEmpty>

      <div v-else class="provider-list">
        <section v-for="section in sections" :key="section.key" class="provider-section">
          <h3 class="section-title">{{ section.title }}</h3>

          <NEmpty
            v-if="section.showEmpty && section.rows.length === 0"
            description="暂无自定义供应商"
            size="small"
          />

          <article
            v-for="{ provider, icon } in section.rows"
            :key="provider.id"
            class="provider-card"
          >
            <div class="provider-summary">
              <button
                type="button"
                class="provider-toggle"
                :aria-expanded="isExpanded(provider.id)"
                @click="toggleProvider(provider.id)"
              >
                <span class="expand-icon" :class="{ expanded: isExpanded(provider.id) }">›</span>
                <img
                  v-if="icon"
                  class="provider-icon"
                  :src="icon"
                  :alt="provider.name"
                />
                <span v-else class="provider-fallback" aria-hidden="true">
                  {{ providerInitial(provider.name) }}
                </span>
                <span class="provider-name">{{ provider.name }}</span>
                <NTag v-if="section.builtin" size="tiny" :bordered="false" type="info">内置</NTag>
                <span class="provider-url">{{ provider.baseUrl }}</span>
                <span class="provider-meta">Key {{ keyStatus(provider) }}</span>
                <span class="provider-meta">{{ modelsForProvider(provider.id).length }} 个模型</span>
              </button>
              <div v-if="!readonly" class="row-actions">
                <button
                  type="button"
                  class="row-act row-act-default"
                  @click="emit('edit-provider', provider)"
                >
                  编辑
                </button>
                <button
                  v-if="!section.builtin"
                  type="button"
                  class="row-act row-act-danger"
                  @click="emit('delete-provider', provider.id)"
                >
                  删除
                </button>
              </div>
            </div>

            <div v-if="isExpanded(provider.id)" class="provider-models">
              <div v-if="!readonly" class="model-toolbar">
                <NButton size="small" type="primary" @click="emit('create-model', provider.id)">
                  新建模型
                </NButton>
              </div>
              <NDataTable
                :columns="columns"
                :data="modelsForProvider(provider.id)"
                :loading="loading"
                :bordered="false"
                :single-line="false"
              />
            </div>
          </article>
        </section>
      </div>
    </NSpin>
  </DashboardPanel>
</template>

<style scoped>
.provider-list {
  display: grid;
  gap: 20px;
  padding: 16px 18px 18px;
}
.provider-section {
  display: grid;
  gap: 12px;
}
.section-title {
  margin: 0;
  color: var(--vc-text-strong);
  font-size: 14px;
  font-weight: 650;
}
.provider-card {
  overflow: hidden;
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-control);
}
.provider-summary {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 14px;
  background: #fafbfc;
}
.provider-toggle {
  display: flex;
  min-width: 0;
  flex: 1;
  align-items: center;
  gap: 12px;
  padding: 0;
  color: inherit;
  text-align: left;
  background: transparent;
  border: 0;
  cursor: pointer;
}
.expand-icon {
  color: var(--vc-text);
  font-size: 20px;
  line-height: 1;
  transition: transform 0.15s ease;
}
.expand-icon.expanded {
  transform: rotate(90deg);
}
.provider-icon {
  width: 28px;
  height: 28px;
  flex-shrink: 0;
  padding: 2px;
  object-fit: contain;
  border-radius: 6px;
  background: #fff;
  box-sizing: border-box;
}
.provider-fallback {
  display: inline-flex;
  width: 28px;
  height: 28px;
  flex-shrink: 0;
  align-items: center;
  justify-content: center;
  border-radius: 6px;
  background: #e8ecf3;
  color: var(--vc-text-strong);
  font-size: 13px;
  font-weight: 650;
}
.provider-name {
  color: var(--vc-text-strong);
  font-weight: 650;
}
.provider-url {
  min-width: 0;
  overflow: hidden;
  flex: 1;
  color: var(--vc-text);
  text-overflow: ellipsis;
  white-space: nowrap;
}
.provider-meta {
  flex-shrink: 0;
  color: var(--vc-text);
  font-size: 12px;
}
.provider-models {
  border-top: 1px solid #eef0f3;
}
.model-toolbar {
  display: flex;
  justify-content: flex-end;
  padding: 12px 14px 0;
}
:deep(.n-empty) {
  padding: 32px 18px;
}
.provider-section :deep(.n-empty) {
  padding: 16px 12px;
}
@media (max-width: 720px) {
  .provider-toggle {
    flex-wrap: wrap;
  }
  .provider-url {
    flex-basis: calc(100% - 32px);
    order: 3;
    margin-left: 32px;
  }
}
</style>
