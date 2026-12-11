<script setup lang="ts">
import {
  formatProbeAt,
  normalizeProbeStatus,
  parseProbeSummary,
  probeStatusLabel,
  probeStatusTagType,
  type ProbeDisplayFields,
  type ProbeSummaryItem,
} from '@/utils/probeDisplay'
import { NButton, NEllipsis, NTag } from 'naive-ui'
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'

/** 展开区最多展示的资源卡片数（硬上限） */
const RESOURCE_CARD_MAX = 40
/** 默认只展示前几行，避免数据集过多时撑满展开区 */
const RESOURCE_CARD_DEFAULT_ROWS = 2
/** 与 .probe-expand-grid 的 minmax 首值保持一致 */
const RESOURCE_CARD_MIN_WIDTH_PX = 220
/** 与 .probe-expand-grid 的 gap 保持一致 */
const RESOURCE_CARD_GAP_PX = 10
/** 超过该字数才显示「展开」；短描述直接全显 */
const DESC_EXPAND_MIN_CHARS = 72

const props = defineProps<{
  fields: ProbeDisplayFields
}>()

const status = computed(() => normalizeProbeStatus(props.fields.probeStatus))
const summary = computed(() => parseProbeSummary(props.fields))

/** 卡片描述展开态，key 为 itemKey */
const descExpanded = reactive<Record<string, boolean>>({})

const gridRef = ref<HTMLElement | null>(null)
const columnCount = ref(1)
const cardsExpanded = ref(false)
let gridObserver: ResizeObserver | null = null

const hasReason = computed(() => {
  const msg = props.fields.probeMessage
  return msg != null && msg !== ''
})

/** 上次成功与上次探测相同时只展示一行，避免重复。 */
const showDistinctLastOk = computed(() => {
  const okAt = props.fields.lastOkAt
  if (okAt == null || okAt === '') {
    return false
  }
  const probeAt = props.fields.lastProbeAt
  if (probeAt == null || probeAt === '') {
    return true
  }
  return okAt !== probeAt
})

const lastProbeWithOkHint = computed(() => {
  if (showDistinctLastOk.value) {
    return false
  }
  const okAt = props.fields.lastOkAt
  return okAt != null && okAt !== '' && okAt === props.fields.lastProbeAt
})

const cappedItems = computed(() => {
  const items = summary.value.items
  if (items.length <= RESOURCE_CARD_MAX) {
    return items
  }
  return items.slice(0, RESOURCE_CARD_MAX)
})

const defaultVisibleCount = computed(() => {
  const cols = columnCount.value
  if (cols < 1) {
    return RESOURCE_CARD_DEFAULT_ROWS
  }
  return cols * RESOURCE_CARD_DEFAULT_ROWS
})

const visibleItems = computed(() => {
  const items = cappedItems.value
  if (cardsExpanded.value) {
    return items
  }
  const limit = defaultVisibleCount.value
  if (items.length <= limit) {
    return items
  }
  return items.slice(0, limit)
})

/** 折叠态下未展示的卡片数（不含硬上限截断） */
const collapsedHiddenCount = computed(() => {
  const extra = cappedItems.value.length - visibleItems.value.length
  if (extra < 0) {
    return 0
  }
  return extra
})

/** 超过硬上限未列出的数量 */
const hardCapHiddenCount = computed(() => {
  const extra = summary.value.items.length - cappedItems.value.length
  if (extra < 0) {
    return 0
  }
  return extra
})

const canToggleCards = computed(() => {
  return cappedItems.value.length > defaultVisibleCount.value
})

const resourceTitle = computed(() => {
  if (summary.value.kindLabel !== '') {
    return `可用${summary.value.kindLabel}`
  }
  return '可用资源'
})

/** Langfuse 项目级 Key 只对应一个项目，不走「可用资源」卡片列表。 */
const isLangfuseProjectSummary = computed(() => summary.value.kind === 'projects')

const langfuseProject = computed(() => {
  if (!isLangfuseProjectSummary.value) {
    return null
  }
  if (summary.value.items.length === 0) {
    return null
  }
  return summary.value.items[0]
})

/** 数据集 / 工具等才展示资源卡片区 */
const showResourceCards = computed(() => {
  if (isLangfuseProjectSummary.value) {
    return false
  }
  if (summary.value.kind === 'unavailable' || summary.value.kind === 'raw') {
    return true
  }
  if (summary.value.kind === 'none') {
    return true
  }
  return cappedItems.value.length > 0 || summary.value.total > 0
})

function itemKey(item: ProbeSummaryItem, index: number): string {
  if (item.id != null && item.id !== '') {
    return item.id
  }
  return `${index}-${item.name}`
}

function formatCount(value: number | null | undefined): string {
  if (value == null) {
    return '—'
  }
  return String(value)
}

function isDescExpandable(description: string | null | undefined): boolean {
  if (description == null || description === '') {
    return false
  }
  return description.length > DESC_EXPAND_MIN_CHARS
}

function isDescOpen(key: string): boolean {
  return descExpanded[key] === true
}

function toggleDesc(key: string): void {
  descExpanded[key] = !isDescOpen(key)
}

function toggleCardsExpanded(): void {
  cardsExpanded.value = !cardsExpanded.value
}

function updateColumnCount(): void {
  const el = gridRef.value
  if (el == null) {
    return
  }
  const width = el.clientWidth
  if (width <= 0) {
    columnCount.value = 1
    return
  }
  const cols = Math.floor(
    (width + RESOURCE_CARD_GAP_PX) / (RESOURCE_CARD_MIN_WIDTH_PX + RESOURCE_CARD_GAP_PX),
  )
  if (cols < 1) {
    columnCount.value = 1
    return
  }
  columnCount.value = cols
}

function detachGridObserver(): void {
  if (gridObserver == null) {
    return
  }
  gridObserver.disconnect()
  gridObserver = null
}

watch(
  gridRef,
  (el) => {
    detachGridObserver()
    if (el == null) {
      return
    }
    gridObserver = new ResizeObserver(() => {
      updateColumnCount()
    })
    gridObserver.observe(el)
    updateColumnCount()
  },
)

watch(
  () => props.fields.probeSummary,
  () => {
    cardsExpanded.value = false
  },
)

onBeforeUnmount(() => {
  detachGridObserver()
})
</script>

<template>
  <div class="probe-expand">
    <section class="probe-expand-section">
      <h3 class="probe-expand-section-label">探活</h3>
      <dl class="probe-expand-dl">
        <div class="probe-expand-row">
          <dt>状态</dt>
          <dd>
            <NTag size="small" :bordered="false" :type="probeStatusTagType(status)">
              {{ probeStatusLabel(status) }}
            </NTag>
          </dd>
        </div>
        <div class="probe-expand-row">
          <dt>上次探测</dt>
          <dd>
            {{ formatProbeAt(fields.lastProbeAt) }}
            <span v-if="lastProbeWithOkHint" class="probe-expand-hint">（成功）</span>
          </dd>
        </div>
        <div v-if="showDistinctLastOk" class="probe-expand-row">
          <dt>上次成功</dt>
          <dd>{{ formatProbeAt(fields.lastOkAt) }}</dd>
        </div>
        <div v-if="hasReason" class="probe-expand-row probe-expand-reason">
          <dt>原因</dt>
          <dd>{{ fields.probeMessage }}</dd>
        </div>
      </dl>
    </section>

    <section v-if="langfuseProject != null" class="probe-expand-section probe-expand-project">
      <h3 class="probe-expand-section-label">项目信息</h3>
      <dl class="probe-project-card">
        <div v-if="langfuseProject.organizationName" class="probe-expand-row">
          <dt>组织</dt>
          <dd>{{ langfuseProject.organizationName }}</dd>
        </div>
        <div class="probe-expand-row">
          <dt>项目</dt>
          <dd>{{ langfuseProject.name }}</dd>
        </div>
        <div v-if="langfuseProject.id" class="probe-expand-row">
          <dt>项目 ID</dt>
          <dd class="probe-expand-mono">{{ langfuseProject.id }}</dd>
        </div>
      </dl>
    </section>
    <section v-else-if="isLangfuseProjectSummary" class="probe-expand-section probe-expand-project">
      <h3 class="probe-expand-section-label">项目信息</h3>
      <p class="probe-expand-muted">密钥校验通过，未返回项目名</p>
    </section>

    <div v-if="showResourceCards" class="probe-expand-body">
      <div class="probe-expand-section-head">
        <span class="probe-expand-section-title">{{ resourceTitle }}</span>
        <span v-if="summary.total > 0" class="probe-expand-count">{{ summary.total }}</span>
      </div>

      <p v-if="summary.kind === 'unavailable'" class="probe-expand-empty">
        {{ summary.shortLabel }}
      </p>
      <p v-else-if="summary.kind === 'raw'" class="probe-expand-raw">
        {{ summary.shortLabel }}
      </p>
      <p v-else-if="summary.kind === 'none'" class="probe-expand-empty">
        暂无资源摘要，可尝试「刷新」
      </p>
      <template v-else-if="visibleItems.length > 0 || cappedItems.length > 0">
        <div ref="gridRef" class="probe-expand-grid">
          <article
            v-for="(item, index) in visibleItems"
            :key="itemKey(item, index)"
            class="probe-resource-card"
          >
            <h4 class="probe-resource-name">{{ item.name }}</h4>

            <div v-if="summary.kind === 'datasets'" class="probe-resource-stats">
              <span class="probe-stat-chip">
                <span class="probe-stat-label">文档</span>
                <strong>{{ formatCount(item.documentCount) }}</strong>
              </span>
              <span class="probe-stat-chip">
                <span class="probe-stat-label">切片</span>
                <strong>{{ formatCount(item.chunkCount) }}</strong>
              </span>
            </div>

            <div v-if="item.description" class="probe-resource-desc-wrap">
              <p
                class="probe-resource-desc"
                :class="{ 'is-expanded': isDescOpen(itemKey(item, index)) }"
              >
                {{ item.description }}
              </p>
              <button
                v-if="isDescExpandable(item.description)"
                type="button"
                class="probe-desc-toggle"
                @click="toggleDesc(itemKey(item, index))"
              >
                {{ isDescOpen(itemKey(item, index)) ? '收起' : '展开' }}
              </button>
            </div>

            <div v-if="item.embeddingModel" class="probe-resource-model">
              <NEllipsis :tooltip="{ maxWidth: 360 }">
                {{ item.embeddingModel }}
              </NEllipsis>
            </div>
          </article>
        </div>
        <div v-if="canToggleCards" class="probe-cards-more">
          <NButton size="small" secondary type="primary" @click="toggleCardsExpanded">
            <template v-if="cardsExpanded">收起</template>
            <template v-else>展开全部（另有 {{ collapsedHiddenCount }} 项）</template>
          </NButton>
        </div>
        <p v-if="hardCapHiddenCount > 0" class="probe-expand-more">
          另有 {{ hardCapHiddenCount }} 项未列出
        </p>
      </template>
      <p v-else class="probe-expand-empty">
        暂无已登记的{{ summary.kindLabel || '资源' }}
      </p>
    </div>
  </div>
</template>

<style scoped>
.probe-expand {
  padding: 4px 8px 12px 36px;
  text-align: left;
}
.probe-expand-section {
  min-width: 0;
  margin-bottom: 12px;
}
.probe-expand-project {
  margin-bottom: 14px;
}
.probe-project-card {
  margin: 0;
  display: grid;
  gap: 8px;
  padding: 12px 14px;
  border-radius: var(--vc-radius-control);
  border: 1px solid rgba(6, 182, 212, 0.16);
  background: rgba(6, 182, 212, 0.08);
  max-width: 480px;
}
.probe-expand-section-label {
  margin: 0 0 8px;
  font-size: 13px;
  font-weight: 700;
  letter-spacing: 0.02em;
  color: var(--vc-text-strong);
}
.probe-expand-dl {
  margin: 0;
  display: grid;
  gap: 6px 0;
}
.probe-expand-row {
  display: grid;
  grid-template-columns: 64px minmax(0, 1fr);
  align-items: start;
  column-gap: 12px;
  font-size: 13px;
  line-height: 1.45;
  color: var(--vc-text);
}
.probe-expand-row dt {
  margin: 0;
  color: var(--vc-muted);
  font-weight: 500;
}
.probe-expand-row dd {
  margin: 0;
  min-width: 0;
  word-break: break-word;
}
.probe-expand-hint {
  margin-left: 4px;
  color: var(--vc-muted);
  font-size: 12px;
}
.probe-expand-muted {
  margin: 0;
  font-size: 13px;
  color: var(--vc-muted);
}
.probe-expand-mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 12px;
  word-break: break-all;
}
.probe-expand-reason dd {
  color: #b45309;
}
.probe-expand-section-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}
.probe-expand-section-title {
  font-size: 13px;
  font-weight: 650;
  color: var(--vc-text-strong);
}
.probe-expand-count {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 20px;
  height: 20px;
  padding: 0 6px;
  border-radius: var(--vc-radius-pill);
  background: var(--vc-accent-wash-lg);
  color: var(--vc-accent);
  font-size: 12px;
  font-weight: 600;
}
.probe-expand-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 10px;
}
.probe-resource-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px 14px;
  border: 1px solid rgba(6, 182, 212, 0.16);
  border-radius: var(--vc-radius-control);
  background: rgba(6, 182, 212, 0.08);
  min-height: 0;
}
.probe-resource-name {
  margin: 0;
  font-size: 13px;
  font-weight: 650;
  line-height: 1.35;
  color: var(--vc-text-strong);
  word-break: break-word;
}
.probe-resource-stats {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.probe-stat-chip {
  display: inline-flex;
  align-items: baseline;
  gap: 4px;
  padding: 2px 8px;
  border-radius: var(--vc-radius-dense);
  background: rgba(255, 255, 255, 0.78);
  border: 1px solid rgba(6, 182, 212, 0.14);
  font-size: 12px;
  color: var(--vc-text-strong);
}
.probe-stat-chip strong {
  font-weight: 650;
  font-variant-numeric: tabular-nums;
}
.probe-stat-label {
  color: var(--vc-muted);
  font-weight: 500;
}
.probe-resource-desc-wrap {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
  min-width: 0;
}
.probe-resource-desc {
  margin: 0;
  font-size: 12px;
  line-height: 1.5;
  color: var(--vc-muted);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  word-break: break-word;
}
.probe-resource-desc.is-expanded {
  display: block;
  -webkit-line-clamp: unset;
  overflow: visible;
  max-height: 160px;
  overflow-y: auto;
  padding-right: 2px;
}
.probe-desc-toggle {
  padding: 0;
  border: none;
  background: transparent;
  font: inherit;
  font-size: 12px;
  font-weight: 500;
  color: var(--vc-accent);
  cursor: pointer;
  line-height: 1.3;
}
.probe-desc-toggle:hover {
  color: var(--vc-accent-hover);
}
.probe-desc-toggle:focus-visible {
  outline: 2px solid var(--vc-accent-ring);
  outline-offset: 1px;
  border-radius: 2px;
}
.probe-cards-more {
  display: flex;
  justify-content: center;
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px dashed rgba(15, 23, 42, 0.1);
}
.probe-resource-model {
  margin-top: auto;
  padding-top: 2px;
  font-size: 11px;
  line-height: 1.35;
  color: var(--vc-muted);
  min-width: 0;
}
.probe-expand-empty,
.probe-expand-raw,
.probe-expand-more {
  margin: 0;
  font-size: 12px;
  line-height: 1.45;
  color: var(--vc-muted);
}
.probe-expand-raw {
  white-space: pre-wrap;
  word-break: break-word;
  color: var(--vc-text);
}
</style>
