<script setup lang="ts">
import { apiErrorMessage } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import {
  importCorpusFile,
  listChunkPresets,
  patchCorpus,
  searchRag,
} from '@/api/rag'
import CorpusDocumentsPanel from '@/components/CorpusDocumentsPanel.vue'
import { useSystemModels } from '@/composables/useSystemModels'
import type { RagChunkPreset, RagCorpusDetail, RagCorpusPatchBody, RagSearchHit, RagSearchResponse } from '@/types/admin'
import {
  CHUNK_PRESET_GENERAL,
  CHUNK_PRESET_REINDEX_HINT,
  CHUNK_PRESET_SEMANTIC,
  chunkPresetSelectOptions,
} from '@/utils/chunkPresets'
import { SYSTEM_EMBEDDING_ALIAS } from '@/utils/systemModelLabels'
import { ragSearchScoreLabel, ragSearchScorePercent, ragSourceLabel, ragStatusLabel, ragStatusTagType, corpusOriginLabel, chunkPolicyLabel } from '@/utils/ragStatus'
import type { FormInst, FormRules } from 'naive-ui'
import {
  NAlert,
  NButton,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NSelect,
  NSwitch,
  NTabPane,
  NTabs,
  NTag,
  NUpload,
  useDialog,
  useMessage,
  useNotification,
  type UploadCustomRequestOptions,
} from 'naive-ui'
import { computed, reactive, ref, watch } from 'vue'

const DEFAULT_SEARCH_TOP_K = 0
const DETAIL_TAB_OVERVIEW = 'overview'
const SEARCH_HIT_PREVIEW_MAX_LINES = 6
const searchHitPreviewMaxLines = SEARCH_HIT_PREVIEW_MAX_LINES

const props = defineProps<{
  corpusKey: string
  detail: RagCorpusDetail | null
  detailLoading: boolean
  parserExtensions: string[]
  rebuilding: boolean
}>()

const emit = defineEmits<{
  close: []
  refresh: []
  rebuild: []
  delete: []
  documentActivity: []
}>()

const documentsPanelRef = ref<InstanceType<typeof CorpusDocumentsPanel> | null>(null)

const message = useMessage()
const auth = useAuthStore()
const systemModels = useSystemModels()
const presets = ref<RagChunkPreset[]>([])
let presetsLoaded = false
const notification = useNotification()
const dialog = useDialog()

const activeTab = ref(DETAIL_TAB_OVERVIEW)
const metaFormRef = ref<FormInst | null>(null)
const metaSaving = ref(false)
const searchLoading = ref(false)
const searchResult = ref<RagSearchResponse | null>(null)
const expandedHitIndexes = ref<Set<number>>(new Set())

const searchHits = computed((): RagSearchHit[] => {
  if (searchResult.value == null) {
    return []
  }
  if (searchResult.value.hits != null && searchResult.value.hits.length > 0) {
    return searchResult.value.hits
  }
  if (searchResult.value.content === '') {
    return []
  }
  return [{
    content: searchResult.value.content,
    score: null,
    source: searchResult.value.source,
  }]
})

const metaForm = reactive({
  displayName: '',
  description: '',
  enabled: true,
  chunkPresetId: CHUNK_PRESET_GENERAL,
})

const semanticDisabled = computed(() => {
  return systemModels.settled.value && !systemModels.aliasPresent(SYSTEM_EMBEDDING_ALIAS)
})

const presetOptions = computed(() => {
  const options = chunkPresetSelectOptions(presets.value, semanticDisabled.value)
  const current = metaForm.chunkPresetId
  if (current !== '' && !options.some((option) => option.value === current)) {
    options.unshift({ label: current, value: current })
  }
  return options
})

const selectedPreset = computed(() => {
  for (const preset of presets.value) {
    if (preset.id === metaForm.chunkPresetId) {
      return preset
    }
  }
  return null
})

const searchForm = reactive({
  query: '',
  topK: DEFAULT_SEARCH_TOP_K as number | null,
})

const filterValues = reactive<Record<string, string>>({})

const metaRules: FormRules = {
  displayName: [{ required: true, message: '请填写显示名称', trigger: ['blur', 'input'] }],
}

const isManaged = computed(() => props.detail?.origin === 'MANAGED')
const hasFilterKeys = computed(() => {
  if (props.detail == null || props.detail.filterKeys == null) {
    return false
  }
  return props.detail.filterKeys.length > 0
})

const indexStatus = computed(() => {
  if (props.rebuilding) {
    return 'BUILDING'
  }
  if (props.detail?.index != null) {
    return props.detail.index.status
  }
  return 'EMPTY'
})

const panelTitle = computed(() => {
  if (props.detail != null && props.detail.displayName !== '') {
    return props.detail.displayName
  }
  if (props.corpusKey !== '') {
    return props.corpusKey
  }
  return '场景库详情'
})

const parserHint = computed(() => {
  if (props.parserExtensions.length === 0) {
    return '—'
  }
  return props.parserExtensions.join(', ')
})

const embedLabel = computed(() => {
  if (props.detail?.index == null) {
    return '—'
  }
  const name = props.detail.index.embedModelName
  if (name != null && name !== '') {
    return name
  }
  const id = props.detail.index.embedModelId
  if (id != null && id !== '') {
    return id
  }
  return '—'
})

const embedDimensionsLabel = computed(() => {
  if (props.detail?.index == null) {
    return '—'
  }
  const dims = props.detail.index.embedDimensions
  if (dims == null) {
    return '—'
  }
  return String(dims)
})

const hashLabel = computed(() => {
  if (props.detail?.index == null) {
    return '—'
  }
  const hash = props.detail.index.corpusHashSummary
  if (hash == null || hash === '') {
    return '—'
  }
  return hash
})

const indexMessage = computed(() => {
  if (props.detail?.index == null) {
    return ''
  }
  const msg = props.detail.index.message
  if (msg == null) {
    return ''
  }
  return msg.trim()
})

watch(
  () => props.corpusKey,
  () => {
    activeTab.value = DETAIL_TAB_OVERVIEW
    searchResult.value = null
    expandedHitIndexes.value = new Set()
  },
)

watch(
  () => props.detail,
  (detail) => {
    searchResult.value = null
    expandedHitIndexes.value = new Set()
    if (detail == null) {
      metaForm.displayName = ''
      metaForm.description = ''
      metaForm.enabled = true
      metaForm.chunkPresetId = CHUNK_PRESET_GENERAL
      return
    }
    metaForm.displayName = detail.displayName
    metaForm.description = detail.description ?? ''
    metaForm.enabled = detail.enabled
    metaForm.chunkPresetId = detail.chunkPresetId != null && detail.chunkPresetId !== ''
      ? detail.chunkPresetId
      : CHUNK_PRESET_GENERAL
    if (detail.origin === 'MANAGED') {
      void loadChunkPresets()
    }
    for (const key of Object.keys(filterValues)) {
      delete filterValues[key]
    }
    if (detail.filterKeys != null) {
      for (const key of detail.filterKeys) {
        filterValues[key] = ''
      }
    }
  },
  { immediate: true },
)

async function loadChunkPresets(): Promise<void> {
  if (presetsLoaded) {
    return
  }
  presetsLoaded = true
  void systemModels.refresh()
  try {
    const rows = await listChunkPresets()
    presets.value = rows ?? []
  } catch (err) {
    presetsLoaded = false
    message.error(apiErrorMessage(err, '分块预设加载失败'))
  }
}

async function onSaveMeta(): Promise<void> {
  if (props.detail == null || props.corpusKey === '') {
    return
  }
  try {
    await metaFormRef.value?.validate()
  } catch {
    return
  }
  const previousPreset = props.detail.chunkPresetId != null && props.detail.chunkPresetId !== ''
    ? props.detail.chunkPresetId
    : CHUNK_PRESET_GENERAL
  const presetChanged = isManaged.value && metaForm.chunkPresetId !== previousPreset
  if (presetChanged && metaForm.chunkPresetId === CHUNK_PRESET_SEMANTIC && semanticDisabled.value) {
    message.error('未绑定系统 Embedding，不能使用语义分块')
    return
  }
  metaSaving.value = true
  try {
    const body: RagCorpusPatchBody = {
      displayName: metaForm.displayName.trim(),
      description: metaForm.description,
      enabled: metaForm.enabled,
    }
    if (isManaged.value) {
      body.chunkPresetId = metaForm.chunkPresetId
    }
    await patchCorpus(props.corpusKey, body)
    if (presetChanged) {
      message.success(CHUNK_PRESET_REINDEX_HINT, { duration: 8000 })
    } else {
      message.success('已保存')
    }
    emit('refresh')
  } catch (err) {
    message.error(apiErrorMessage(err, '保存失败'))
  } finally {
    metaSaving.value = false
  }
}

async function onCustomUpload(options: UploadCustomRequestOptions): Promise<void> {
  const file = options.file.file
  if (file == null || props.corpusKey === '') {
    options.onError()
    return
  }
  try {
    const result = await importCorpusFile(props.corpusKey, file)
    const importedCount = result.imported.length
    const nextHint = isManaged.value
      ? '语料已落盘，请在下方文件列表中解析并入库后 Agent 才能检索。'
      : '语料已落盘，请到「概览」重建索引后 Agent 才能检索。'
    message.success(`已导入 ${importedCount} 个文件。${nextHint}`, {
      duration: 6000,
    })
    if (result.skipped.length > 0) {
      const skippedText = result.skipped.join('\n')
      notification.warning({
        title: `跳过 ${result.skipped.length} 个文件`,
        content: skippedText,
        duration: 8000,
        keepAliveOnHover: true,
      })
    }
    options.onFinish()
    emit('refresh')
    emit('documentActivity')
    void documentsPanelRef.value?.reload()
  } catch (err) {
    message.error(apiErrorMessage(err, '导入失败'))
    options.onError()
  }
}

function onRebuild(): void {
  if (props.corpusKey === '') {
    return
  }
  emit('rebuild')
}

async function onSearch(): Promise<void> {
  if (props.corpusKey === '') {
    return
  }
  const query = searchForm.query.trim()
  if (query === '') {
    message.warning('请输入 query')
    return
  }
  searchLoading.value = true
  expandedHitIndexes.value = new Set()
  try {
    const filters: Record<string, string> = {}
    if (props.detail != null && props.detail.filterKeys != null) {
      for (const key of props.detail.filterKeys) {
        const value = filterValues[key]
        if (value != null && value.trim() !== '') {
          filters[key] = value.trim()
        }
      }
    }
    const topK = searchForm.topK ?? DEFAULT_SEARCH_TOP_K
    searchResult.value = await searchRag({
      corpus: props.corpusKey,
      query,
      topK,
      filters,
    })
  } catch (err) {
    message.error(apiErrorMessage(err, '检索失败'))
  } finally {
    searchLoading.value = false
  }
}

function hitScorePercent(hit: RagSearchHit): number | null {
  return ragSearchScorePercent(hit.score)
}

function searchHitNeedsExpand(text: string): boolean {
  if (text === '') {
    return false
  }
  return text.split(/\r?\n/).length > SEARCH_HIT_PREVIEW_MAX_LINES
}

function isHitExpanded(index: number): boolean {
  return expandedHitIndexes.value.has(index)
}

function toggleHitExpanded(index: number): void {
  const next = new Set(expandedHitIndexes.value)
  if (next.has(index)) {
    next.delete(index)
  } else {
    next.add(index)
  }
  expandedHitIndexes.value = next
}

function onDelete(): void {
  if (!isManaged.value) {
    return
  }
  dialog.warning({
    title: '删除场景库',
    content: `确定删除 ${props.corpusKey}？语料目录与索引将被移除，不可恢复。`,
    positiveText: '删除',
    negativeText: '取消',
    onPositiveClick: () => {
      emit('delete')
    },
  })
}
</script>

<template>
  <div class="detail-panel">
    <header class="panel-hero">
      <div class="panel-hero-main">
        <div class="panel-hero-tags">
          <NTag v-if="detail != null" size="small" :type="ragStatusTagType(indexStatus)" :bordered="false">
            {{ ragStatusLabel(indexStatus) }}
          </NTag>
          <NTag v-if="detail?.indexStale" size="small" type="warning" :bordered="false">索引待更新</NTag>
          <NTag v-if="detail != null" size="small" :type="detail.enabled ? 'success' : 'default'" :bordered="false">
            {{ detail.enabled ? '已启用' : '已停用' }}
          </NTag>
        </div>
        <h2 class="panel-title">{{ panelTitle }}</h2>
        <div class="panel-key-row">
          <span class="panel-key-label">Key</span>
          <code class="panel-key">{{ corpusKey }}</code>
        </div>
      </div>
    </header>

    <div v-if="detailLoading" class="loading-hint">加载中…</div>
    <template v-else-if="detail != null">
      <NTabs v-model:value="activeTab" type="line" animated class="detail-tabs">
        <NTabPane name="overview" tab="概览">
          <div v-if="detail.exactIndexError" class="alert-banner error">
            精确索引异常：{{ detail.exactIndexError }}
          </div>

          <section class="block">
            <div class="block-head">
              <h3 class="block-title">索引状态</h3>
              <NButton
                v-if="auth.isAdminOrAbove && !isManaged"
                type="primary"
                size="small"
                :loading="rebuilding"
                @click="onRebuild"
              >
                重建索引
              </NButton>
            </div>
            <div class="stat-grid">
              <div class="stat-card">
                <div class="stat-label">文档数</div>
                <div class="stat-value">{{ detail.documentCount }}</div>
              </div>
              <div class="stat-card">
                <div class="stat-label">索引</div>
                <div class="stat-value stat-value-sm">{{ ragStatusLabel(indexStatus) }}</div>
              </div>
              <div class="stat-card">
                <div class="stat-label">Embedding</div>
                <div class="stat-value stat-value-sm" :title="embedLabel">{{ embedLabel }}</div>
              </div>
              <div class="stat-card">
                <div class="stat-label">向量维度</div>
                <div class="stat-value">{{ embedDimensionsLabel }}</div>
              </div>
            </div>
            <div v-if="detail.index != null" class="index-extra">
              <div class="index-extra-row">
                <span class="index-extra-label">语料指纹</span>
                <code class="index-hash">{{ hashLabel }}</code>
              </div>
              <p v-if="indexMessage !== ''" class="index-message">{{ indexMessage }}</p>
            </div>
          </section>

          <section class="block">
            <h3 class="block-title">库信息</h3>
            <div class="overview-grid">
              <div class="form-card">
                <h4 class="card-title">可编辑</h4>
                <NForm
                  ref="metaFormRef"
                  :model="metaForm"
                  :rules="metaRules"
                  :disabled="!auth.isAdminOrAbove"
                  label-placement="top"
                >
                  <NFormItem label="显示名称" path="displayName">
                    <NInput v-model:value="metaForm.displayName" />
                  </NFormItem>
                  <NFormItem label="描述" path="description">
                    <NInput v-model:value="metaForm.description" type="textarea" :rows="3" placeholder="可选，便于识别用途" />
                  </NFormItem>
                  <NFormItem v-if="isManaged" label="分块预设" path="chunkPresetId">
                    <div class="preset-field">
                      <NSelect
                        v-model:value="metaForm.chunkPresetId"
                        :options="presetOptions"
                      />
                      <p v-if="selectedPreset != null" class="preset-hint">{{ selectedPreset.description }}</p>
                      <p v-if="semanticDisabled" class="preset-hint">语义分块需要先绑定系统 Embedding。</p>
                      <p class="preset-hint">修改分块预设不会自动重切已入库文件，保存后请「入库待处理」或「全部重新入库」。</p>
                    </div>
                  </NFormItem>
                  <NFormItem label="启用">
                    <div class="switch-row">
                      <NSwitch v-model:value="metaForm.enabled" />
                      <span class="switch-hint">{{ metaForm.enabled ? 'Agent 可检索此库' : '已停用，不参与检索' }}</span>
                    </div>
                  </NFormItem>
                </NForm>
                <div v-if="auth.isAdminOrAbove" class="action-row">
                  <NButton type="primary" :loading="metaSaving" @click="onSaveMeta">保存</NButton>
                  <NButton v-if="isManaged" type="error" secondary @click="onDelete">删除库</NButton>
                  <NButton v-else disabled title="内置库不可删除">删除库</NButton>
                </div>
              </div>

              <div class="info-card">
                <h4 class="card-title">库配置</h4>
                <dl class="info-list">
                  <div class="info-row">
                    <dt>来源</dt>
                    <dd>
                      <NTag size="small" :type="detail.origin === 'BUNDLED' ? 'info' : 'success'" :bordered="false">
                        {{ corpusOriginLabel(detail.origin) }}
                      </NTag>
                    </dd>
                  </div>
                  <div class="info-row">
                    <dt>语料目录</dt>
                    <dd>{{ detail.directoryName || '—' }}</dd>
                  </div>
                  <div class="info-row">
                    <dt>默认 topK</dt>
                    <dd>{{ detail.topK }}<span class="info-note">（创建后不可改）</span></dd>
                  </div>
                  <div v-if="!isManaged" class="info-row">
                    <dt>切块策略</dt>
                    <dd>{{ chunkPolicyLabel(detail.chunkPolicyType) }}</dd>
                  </div>
                  <div v-if="hasFilterKeys" class="info-row">
                    <dt>过滤字段</dt>
                    <dd>{{ detail.filterKeys!.join('、') }}</dd>
                  </div>
                </dl>
              </div>
            </div>
          </section>
        </NTabPane>

        <NTabPane name="corpus" tab="语料">
          <section class="block block-last">
            <h3 class="block-title">导入语料</h3>
            <NAlert v-if="!auth.isAdminOrAbove" type="info" :bordered="false" class="tip-alert">
              仅管理员可导入语料；当前账号可浏览与检索验证。
            </NAlert>
            <NAlert v-else type="info" :bordered="false" class="tip-alert">
              <template v-if="isManaged">
                支持 {{ parserHint }}。导入后仅落盘为「已上传」，须在文件列表中先解析再入库后才能检索。
              </template>
              <template v-else>
                支持 {{ parserHint }}。文件导入后仅落盘，须回到「概览」重建索引后 Agent 才能检索到新内容。
              </template>
            </NAlert>
            <div v-if="auth.isAdminOrAbove" class="upload-zone">
              <NUpload :custom-request="onCustomUpload" :max="1" accept="*" :show-file-list="false">
                <div class="upload-trigger">
                  <span class="upload-title">选择文件或 zip</span>
                  <span class="upload-desc">单次上传一个文件，zip 会按目录结构解压</span>
                </div>
              </NUpload>
            </div>
            <div v-if="isManaged" class="managed-docs">
              <h3 class="block-title">文件台账</h3>
              <CorpusDocumentsPanel
                ref="documentsPanelRef"
                :corpus-key="corpusKey"
                :document-stats="detail.documentStats"
                @activity="emit('documentActivity')"
                @refresh-detail="emit('refresh')"
              />
            </div>
          </section>
        </NTabPane>

        <NTabPane name="search" tab="检索验证">
          <section class="block block-last">
            <h3 class="block-title">检索验证</h3>
            <p class="block-desc">输入问题或关键词，验证当前索引能否命中预期内容。</p>
            <div class="search-layout">
              <NForm label-placement="top" class="search-form">
                <NFormItem label="检索内容">
                  <NInput
                    v-model:value="searchForm.query"
                    type="textarea"
                    :rows="3"
                    placeholder="例如：CREATE TABLE 语法"
                    @keydown.enter.ctrl="onSearch"
                  />
                </NFormItem>
                <NFormItem label="返回条数">
                  <div class="number-field-row">
                    <NInputNumber
                      v-model:value="searchForm.topK"
                      :min="0"
                      :max="50"
                      class="number-field-input"
                    />
                    <span class="field-hint">0 表示使用库默认（{{ detail.topK }} 条）</span>
                  </div>
                </NFormItem>
                <template v-if="hasFilterKeys">
                  <NFormItem v-for="key in detail.filterKeys" :key="key" :label="`过滤 · ${key}`">
                    <NInput v-model:value="filterValues[key]" :placeholder="`限定 ${key}`" />
                  </NFormItem>
                </template>
              </NForm>
              <NButton type="primary" :loading="searchLoading" @click="onSearch">开始检索</NButton>

              <div v-if="searchResult != null" class="search-result">
                <div class="search-result-head">
                  <div class="search-result-summary">
                    <span class="search-hit-count">{{ searchResult.hitCount }}</span>
                    <span class="search-hit-label">条命中</span>
                  </div>
                  <NTag
                    size="small"
                    :type="searchResult.corpusAvailable ? 'success' : 'warning'"
                    :bordered="false"
                  >
                    {{ searchResult.corpusAvailable ? '索引可用' : '索引不可用' }}
                  </NTag>
                </div>

                <div v-if="searchHits.length > 0" class="search-hit-list">
                  <article
                    v-for="(hit, index) in searchHits"
                    :key="index"
                    class="search-hit-card"
                  >
                    <div class="search-hit-card-head">
                      <span class="search-hit-rank">#{{ index + 1 }}</span>
                      <div class="search-hit-card-meta">
                        <NTag size="small" :bordered="false">{{ ragSourceLabel(hit.source) }}</NTag>
                        <div
                          v-if="hitScorePercent(hit) != null && hit.source !== 'EXACT'"
                          class="search-hit-score-wrap"
                        >
                          <div class="search-hit-score-bar" :title="ragSearchScoreLabel(hit.score, hit.source) ?? ''">
                            <div
                              class="search-hit-score-fill"
                              :style="{ width: `${hitScorePercent(hit)}%` }"
                            />
                          </div>
                          <span class="search-hit-score">{{ ragSearchScoreLabel(hit.score, hit.source) }}</span>
                        </div>
                        <span v-else-if="ragSearchScoreLabel(hit.score, hit.source)" class="search-hit-score">
                          {{ ragSearchScoreLabel(hit.score, hit.source) }}
                        </span>
                      </div>
                    </div>
                    <pre
                      class="search-hit-content"
                      :class="{ 'is-collapsed': !isHitExpanded(index) && searchHitNeedsExpand(hit.content) }"
                    >{{ hit.content }}</pre>
                    <button
                      v-if="searchHitNeedsExpand(hit.content)"
                      type="button"
                      class="search-hit-toggle"
                      @click="toggleHitExpanded(index)"
                    >
                      {{ isHitExpanded(index) ? '收起' : '展开全文' }}
                    </button>
                  </article>
                </div>
                <p v-else class="search-empty">无正文预览，可能未命中或结果为空。</p>
              </div>
            </div>
          </section>
        </NTabPane>
      </NTabs>
    </template>
    <div v-else class="loading-hint">未找到语料库</div>
  </div>
</template>

<style scoped>
.detail-panel {
  display: flex;
  flex-direction: column;
  width: 100%;
  min-width: 0;
  box-sizing: border-box;
  padding: 0 20px 20px;
  min-height: 360px;
}
.panel-hero {
  padding: 18px 0 16px;
  margin-bottom: 4px;
  border-bottom: 1px solid #eef0f3;
}
.panel-hero-main {
  min-width: 0;
}
.panel-hero-tags {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-bottom: 8px;
}
.panel-title {
  margin: 0;
  font-size: 20px;
  font-weight: 650;
  letter-spacing: -0.01em;
  color: var(--vc-text-strong);
  line-height: 1.35;
  word-break: break-word;
}
.panel-key-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: 8px;
}
.panel-key-label {
  font-size: 12px;
  font-weight: 600;
  color: #8b909a;
  flex-shrink: 0;
  line-height: 1;
  display: inline-flex;
  align-items: center;
  min-height: 22px;
}
.panel-key {
  font-size: 12px;
  line-height: 1.25;
  display: inline-flex;
  align-items: center;
  min-height: 22px;
  box-sizing: border-box;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  color: #5c6370;
  background: #f3f4f6;
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-dense);
  padding: 2px 8px;
  word-break: break-all;
}
.detail-tabs {
  flex: 1;
  width: 100%;
  min-width: 0;
  margin-top: 4px;
}
.detail-tabs :deep(.n-tabs-nav) {
  width: 100%;
}
.detail-tabs :deep(.n-tabs-pane-wrapper),
.detail-tabs :deep(.n-tab-pane) {
  width: 100%;
  padding-top: 16px;
}
.detail-tabs :deep(.n-form) {
  width: 100%;
}
.detail-tabs :deep(.n-form-item .n-form-item-blank) {
  width: 100%;
}
.detail-tabs :deep(.n-input),
.detail-tabs :deep(.n-input-number) {
  width: 100%;
}
.block {
  width: 100%;
  box-sizing: border-box;
  margin-bottom: 24px;
}
.block-last {
  margin-bottom: 0;
}
.block-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}
.block-title {
  margin: 0 0 12px;
  font-size: 14px;
  font-weight: 650;
  color: var(--vc-text-strong);
}
.block-head .block-title {
  margin-bottom: 0;
}
.block-desc {
  margin: -4px 0 14px;
  font-size: 13px;
  line-height: 1.5;
  color: #8b909a;
}
.alert-banner {
  margin-bottom: 14px;
  padding: 10px 12px;
  border-radius: var(--vc-radius-control);
  font-size: 13px;
  line-height: 1.5;
}
.alert-banner.error {
  color: #b42318;
  background: #fef3f2;
  border: 1px solid #fecdca;
}
.stat-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
}
.stat-card {
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-card);
  background: #fafbfc;
  padding: 12px 14px;
  min-height: 72px;
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 4px;
}
.stat-label {
  font-size: 12px;
  font-weight: 600;
  color: #8b909a;
}
.stat-value {
  font-size: 20px;
  font-weight: 650;
  color: var(--vc-text-strong);
  line-height: 1.2;
}
.stat-value-sm {
  font-size: 14px;
  font-weight: 650;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.index-extra {
  margin-top: 12px;
  padding: 12px 14px;
  border: 1px solid #eef0f3;
  border-radius: var(--vc-radius-control);
  background: #fff;
}
.index-extra-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}
.index-extra-label {
  font-size: 12px;
  font-weight: 600;
  color: #8b909a;
  flex-shrink: 0;
}
.index-hash {
  font-size: 12px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  color: #5c6370;
  word-break: break-all;
}
.index-message {
  margin: 8px 0 0;
  font-size: 12px;
  line-height: 1.5;
  color: #8b909a;
}
.overview-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(260px, 320px);
  gap: 14px;
  align-items: start;
}
.form-card,
.info-card {
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-card);
  background: #fff;
  padding: 16px 18px;
  box-shadow: 0 1px 2px rgba(67, 72, 91, 0.03);
}
.info-card {
  background: #fafbfc;
}
.card-title {
  margin: 0 0 14px;
  font-size: 12px;
  font-weight: 650;
  letter-spacing: 0.02em;
  text-transform: uppercase;
  color: #8b909a;
}
.info-list {
  margin: 0;
}
.info-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  padding: 9px 0;
  border-bottom: 1px solid #eef0f3;
  font-size: 13px;
  line-height: 1.4;
}
.info-row:last-child {
  border-bottom: none;
  padding-bottom: 0;
}
.info-row dt {
  margin: 0;
  color: #8b909a;
  flex-shrink: 0;
  line-height: 1.4;
}
.info-row dd {
  margin: 0;
  color: var(--vc-text-strong);
  text-align: right;
  word-break: break-word;
  line-height: 1.4;
  flex: 1;
  min-width: 0;
}
.info-note {
  display: inline;
  margin-left: 4px;
  font-size: 11px;
  color: #8b909a;
  font-weight: 400;
  white-space: nowrap;
}
.number-field-row {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
}
.number-field-row :deep(.n-input-number) {
  width: 120px;
}
.number-field-input {
  flex-shrink: 0;
}
.number-field-row .field-hint {
  margin: 0;
  flex: 1;
  min-width: 0;
}
.switch-row {
  display: flex;
  align-items: center;
  gap: 10px;
}
.switch-hint,
.field-hint {
  font-size: 12px;
  color: #8b909a;
  line-height: 1.4;
}
.switch-hint {
  margin: 0;
}
.preset-field {
  width: 100%;
}
.preset-hint {
  margin: 6px 0 0;
  font-size: 12px;
  color: #8b909a;
  line-height: 1.4;
}
.field-hint {
  margin: 0;
}
.action-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 14px;
  padding-top: 14px;
  border-top: 1px solid #eef0f3;
}
.tip-alert {
  margin-bottom: 14px;
}
.managed-docs {
  margin-top: 24px;
  padding-top: 20px;
  border-top: 1px solid #eef0f3;
}
.upload-zone {
  border: 1px dashed #d5d7db;
  border-radius: var(--vc-radius-card);
  background: #fafbfc;
  transition:
    border-color 0.15s ease,
    background-color 0.15s ease;
}
.upload-zone:hover {
  border-color: var(--vc-accent-edge);
  background: var(--vc-accent-wash);
}
.upload-zone :deep(.n-upload) {
  width: 100%;
}
.upload-zone :deep(.n-upload-trigger) {
  width: 100%;
}
.upload-trigger {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  width: 100%;
  min-height: 120px;
  padding: 20px;
  cursor: pointer;
  text-align: center;
}
.upload-title {
  font-size: 14px;
  font-weight: 650;
  color: var(--vc-text-strong);
}
.upload-desc {
  font-size: 12px;
  color: #8b909a;
}
.search-layout {
  width: 100%;
  max-width: none;
}
.search-form {
  margin-bottom: 12px;
}
.search-result {
  margin-top: 16px;
  padding: 16px 18px;
  background: linear-gradient(180deg, #f8f9fb 0%, #fafbfc 100%);
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-card);
  width: 100%;
  box-sizing: border-box;
}
.search-result-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 14px;
  padding-bottom: 12px;
  border-bottom: 1px solid #eef0f3;
}
.search-result-summary {
  display: flex;
  align-items: baseline;
  gap: 4px;
}
.search-hit-count {
  font-size: 22px;
  font-weight: 700;
  line-height: 1;
  color: var(--vc-text-strong);
  font-variant-numeric: tabular-nums;
}
.search-hit-label {
  font-size: 13px;
  font-weight: 600;
  color: #8b909a;
}
.search-hit-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.search-hit-card {
  overflow: hidden;
  background: #fff;
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-control);
  box-shadow: 0 1px 2px rgba(67, 72, 91, 0.04);
}
.search-hit-card-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  padding: 10px 14px;
  background: #fafbfc;
  border-bottom: 1px solid #eef0f3;
}
.search-hit-rank {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 28px;
  height: 22px;
  padding: 0 6px;
  font-size: 11px;
  font-weight: 700;
  color: #5c6370;
  background: #eef0f3;
  border-radius: var(--vc-radius-dense);
  font-variant-numeric: tabular-nums;
}
.search-hit-card-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  flex: 1;
  min-width: 0;
}
.search-hit-score-wrap {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 140px;
  flex: 1;
  max-width: 220px;
}
.search-hit-score-bar {
  flex: 1;
  height: 6px;
  background: #eef0f3;
  border-radius: var(--vc-radius-pill);
  overflow: hidden;
}
.search-hit-score-fill {
  height: 100%;
  background: linear-gradient(90deg, #7eb8f7 0%, var(--vc-accent, #2080f0) 100%);
  border-radius: var(--vc-radius-pill);
  transition: width 0.25s ease;
}
.search-hit-score {
  font-size: 12px;
  font-weight: 600;
  color: var(--vc-accent-pressed);
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}
.search-hit-content {
  margin: 0;
  padding: 12px 14px 14px;
  font-family: inherit;
  font-size: 13px;
  line-height: 1.65;
  white-space: pre-wrap;
  word-break: break-word;
  color: var(--vc-text);
}
.search-hit-content.is-collapsed {
  max-height: calc(1.65em * v-bind(searchHitPreviewMaxLines));
  overflow: hidden;
  position: relative;
}
.search-hit-content.is-collapsed::after {
  content: '';
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  height: 48px;
  background: linear-gradient(180deg, rgba(255, 255, 255, 0) 0%, #fff 100%);
  pointer-events: none;
}
.search-hit-toggle {
  margin: 0 14px 14px;
  padding: 0;
  border: none;
  background: none;
  font-size: 12px;
  font-weight: 600;
  color: var(--vc-accent-pressed);
  cursor: pointer;
}
.search-hit-toggle:hover {
  text-decoration: underline;
}
.search-empty {
  margin: 0;
  font-size: 13px;
  color: #8b909a;
}
.loading-hint {
  color: var(--vc-muted);
  font-size: 14px;
  padding: 24px 0;
}
@media (max-width: 960px) {
  .stat-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .overview-grid {
    grid-template-columns: 1fr;
  }
}
</style>
