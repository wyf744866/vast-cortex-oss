<script setup lang="ts">
import type { RemoteBindingEditorState } from '@/utils/agentKnowledgesConfig'
import {
  REMOTE_KNOWLEDGE_RESULT_MAX_CHARS_DEFAULT,
  REMOTE_KNOWLEDGE_RESULT_MAX_CHARS_MAX,
  REMOTE_KNOWLEDGE_SIMILARITY_THRESHOLD_DEFAULT,
  REMOTE_KNOWLEDGE_TOP_K_DEFAULT,
  REMOTE_KNOWLEDGE_TOP_K_MAX,
  REMOTE_KNOWLEDGE_VECTOR_SIMILARITY_WEIGHT_DEFAULT,
} from '@/constants/remoteKnowledge'
import type { useAgentKnowledgeEditor } from '@/composables/useAgentKnowledgeEditor'
import {
  NFormItem,
  NInput,
  NInputNumber,
  NSelect,
  type SelectOption,
} from 'naive-ui'
import { computed, onMounted, watch } from 'vue'
import { useRouter } from 'vue-router'

const props = defineProps<{
  editor: ReturnType<typeof useAgentKnowledgeEditor>
  disabled?: boolean
}>()

const router = useRouter()

const disabled = computed(() => props.disabled === true)

const remoteConnectionOptions = computed<SelectOption[]>(() =>
  props.editor.enabledRemoteConnections.value.map((item) => ({
    label: item.name,
    value: item.id,
  })),
)

function corpusOriginLabel(origin: string): string {
  if (origin === 'BUNDLED') {
    return 'BUNDLED'
  }
  if (origin === 'MANAGED') {
    return 'MANAGED'
  }
  return origin
}

function goManageKnowledge(): void {
  void router.push({ name: 'knowledge', query: { tab: 'builtin' } })
}

function goManageRemote(): void {
  void router.push({ name: 'knowledge', query: { tab: 'remote' } })
}

function bindingConnectionName(binding: RemoteBindingEditorState): string {
  const id = binding.connectionId
  const row = props.editor.remoteConnections.value.find((item) => item.id === id)
  return row?.name ?? id
}

onMounted(() => {
  props.editor.ensureDatasetsLoadedForBindings()
})

watch(
  () => props.editor.remoteBindings.value.length,
  () => {
    props.editor.ensureDatasetsLoadedForBindings()
  },
)
</script>

<template>
  <div class="resource-panel knowledge-panel">
    <div class="knowledge-block">
      <div class="knowledge-block-head">
        <p class="block-title">本地语料库</p>
        <p class="section-note">
          勾选编排会话可检索的本地语料库；仅列出已启用的库。BUNDLED 为产品内置，MANAGED 为控制台自建。
        </p>
      </div>
      <div class="resource-toolbar">
        <span class="resource-summary-pill">{{ editor.localSelectionSummary.value }}</span>
        <div class="resource-toolbar-right">
          <NInput
            v-model:value="editor.corpusFilter.value"
            clearable
            size="small"
            placeholder="筛选语料库…"
            class="resource-filter"
            :disabled="disabled"
          />
          <div class="resource-actions" role="group" aria-label="本地语料库操作">
            <button type="button" class="resource-act" :disabled="disabled" @click="editor.clearLocal()">
              清空
            </button>
            <span class="resource-act-sep" aria-hidden="true" />
            <button
              type="button"
              class="resource-act resource-act-link"
              :disabled="disabled"
              @click="goManageKnowledge"
            >
              去配置
            </button>
          </div>
        </div>
      </div>
      <div v-if="editor.filteredCorpora.value.length === 0" class="resource-empty">
        {{ editor.corpusFilter.value.trim() !== '' ? '没有匹配的语料库' : '暂无已启用的场景库' }}
      </div>
      <div v-else class="option-grid">
        <button
          v-for="c in editor.filteredCorpora.value"
          :key="c.key"
          type="button"
          class="option-card"
          :class="{ selected: editor.isLocalSelected(c.key) }"
          :disabled="disabled"
          @click="editor.toggleLocal(c.key)"
        >
          <div class="option-card-head">
            <div class="option-card-title" :title="c.displayName">{{ c.displayName }}</div>
            <span
              class="option-card-tag"
              :class="{ 'option-card-tag-managed': c.origin === 'MANAGED' }"
            >{{ corpusOriginLabel(c.origin) }}</span>
          </div>
          <div class="option-card-desc">{{ c.key }}</div>
          <span class="option-card-mark" aria-hidden="true">
            {{ editor.isLocalSelected(c.key) ? '✓' : '+' }}
          </span>
        </button>
      </div>
    </div>

    <div class="knowledge-block">
      <div class="knowledge-block-head">
        <p class="block-title">外部知识库</p>
        <p class="section-note">
          按连接绑定上游数据集；数据集列表实时拉取，不在列表中的已选数据集标为「已失效」。
        </p>
      </div>
      <div class="resource-toolbar">
        <span class="resource-summary-pill">已配置 {{ editor.remoteBindings.value.length }} 个连接</span>
        <div class="resource-toolbar-right">
          <div class="resource-actions" role="group" aria-label="外部知识库操作">
            <button
              type="button"
              class="resource-act"
              :disabled="disabled"
              @click="editor.addRemoteBinding()"
            >
              添加绑定
            </button>
            <span class="resource-act-sep" aria-hidden="true" />
            <button
              type="button"
              class="resource-act resource-act-link"
              :disabled="disabled"
              @click="goManageRemote"
            >
              去配置连接
            </button>
          </div>
        </div>
      </div>

      <div v-if="editor.remoteBindings.value.length === 0" class="resource-empty">
        未绑定外部知识库。点击「添加绑定」选择连接与数据集。
      </div>

      <div v-else class="remote-binding-list">
        <div
          v-for="(binding, index) in editor.remoteBindings.value"
          :key="index"
          class="remote-binding-card"
        >
          <div class="remote-binding-head">
            <div class="remote-binding-head-main">
              <span class="remote-binding-index" aria-hidden="true">{{ String(index + 1).padStart(2, '0') }}</span>
              <div class="remote-binding-title-wrap">
                <span class="remote-binding-title">
                  {{ bindingConnectionName(binding) || `绑定 ${index + 1}` }}
                </span>
                <span class="remote-binding-meta">
                  {{
                    binding.connectionId.trim() === ''
                      ? '未选择连接'
                      : `已选 ${binding.datasets.length} 个数据集`
                  }}
                </span>
              </div>
            </div>
            <button
              type="button"
              class="resource-act resource-act-danger"
              :disabled="disabled"
              @click="editor.removeRemoteBinding(index)"
            >
              移除
            </button>
          </div>

          <div class="remote-binding-body">
            <NFormItem label="连接" label-placement="top" class="remote-field">
              <NSelect
                :value="binding.connectionId || null"
                :options="remoteConnectionOptions"
                filterable
                clearable
                placeholder="选择已启用的外部知识库连接"
                :disabled="disabled"
                @update:value="(v) => editor.onRemoteConnectionChange(index, v == null ? '' : String(v))"
              />
            </NFormItem>
            <NFormItem
              v-if="binding.connectionId.trim() !== ''"
              label="数据集"
              label-placement="top"
              class="remote-field"
            >
              <NSelect
                :value="editor.datasetIdsForBinding(binding)"
                multiple
                filterable
                remote
                clearable
                :options="editor.datasetOptionsForBinding(binding)"
                :loading="binding.datasetLoading"
                :clear-filter-after-select="false"
                placeholder="按名称筛选，下拉到底加载更多"
                :disabled="disabled"
                @update:value="(ids) => editor.onDatasetSelectionChange(index, ids)"
                @search="(kw) => editor.onDatasetSearch(index, kw)"
                @scroll="(e) => editor.onDatasetScroll(index, e)"
                @focus="() => editor.loadDatasetsForBinding(index, binding.datasetListItems.length === 0)"
              />
            </NFormItem>

            <div v-if="binding.connectionId.trim() !== ''" class="retrieval-panel">
              <div class="retrieval-panel-head">
                <div class="retrieval-panel-titles">
                  <span class="retrieval-group-title">检索参数</span>
                  <span class="retrieval-optional-tag">可选</span>
                </div>
                <p class="retrieval-group-hint">
                  留空使用代码缺省，与连接试搜口径一致；仅作用于本 Agent。
                </p>
              </div>
              <div class="retrieval-grid">
                <NFormItem label="topK" class="remote-field">
                  <NInputNumber
                    v-model:value="binding.retrieval.topK"
                    :min="1"
                    :max="REMOTE_KNOWLEDGE_TOP_K_MAX"
                    :precision="0"
                    clearable
                    :placeholder="`缺省 ${REMOTE_KNOWLEDGE_TOP_K_DEFAULT}`"
                    style="width: 100%"
                    :disabled="disabled"
                  />
                </NFormItem>
                <NFormItem label="相似度阈值" class="remote-field">
                  <NInputNumber
                    v-model:value="binding.retrieval.similarityThreshold"
                    :min="0"
                    :max="1"
                    :step="0.05"
                    clearable
                    :placeholder="`缺省 ${REMOTE_KNOWLEDGE_SIMILARITY_THRESHOLD_DEFAULT}`"
                    style="width: 100%"
                    :disabled="disabled"
                  />
                </NFormItem>
                <NFormItem label="单条截断（字符）" class="remote-field">
                  <NInputNumber
                    v-model:value="binding.retrieval.resultMaxChars"
                    :min="1"
                    :max="REMOTE_KNOWLEDGE_RESULT_MAX_CHARS_MAX"
                    :precision="0"
                    clearable
                    :placeholder="`缺省 ${REMOTE_KNOWLEDGE_RESULT_MAX_CHARS_DEFAULT}`"
                    style="width: 100%"
                    :disabled="disabled"
                  />
                </NFormItem>
                <NFormItem label="向量权重（RAGFlow）" class="remote-field">
                  <NInputNumber
                    v-model:value="binding.retrieval.vectorWeight"
                    :min="0"
                    :max="1"
                    :step="0.1"
                    clearable
                    :placeholder="`缺省 ${REMOTE_KNOWLEDGE_VECTOR_SIMILARITY_WEIGHT_DEFAULT}`"
                    style="width: 100%"
                    :disabled="disabled"
                  />
                </NFormItem>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.knowledge-panel {
  display: flex;
  flex-direction: column;
  gap: 20px;
}
.knowledge-block {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.knowledge-block-head {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.block-title {
  margin: 0;
  font-size: 14px;
  font-weight: 650;
  color: var(--vc-text-strong);
}
.resource-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.resource-summary-pill {
  font-size: 12px;
  font-weight: 600;
  color: #6b7280;
  font-variant-numeric: tabular-nums;
}
.resource-toolbar-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-left: auto;
}
.resource-actions {
  display: inline-flex;
  align-items: center;
  gap: 2px;
}
.resource-act {
  border: 0;
  background: #f3f4f6;
  border-radius: var(--vc-radius-dense);
  padding: 4px 10px;
  font: inherit;
  font-size: 12px;
  font-weight: 600;
  color: #111827;
  cursor: pointer;
}
.resource-act:hover:not(:disabled) {
  background: #e5e7eb;
  color: #030712;
}
.resource-act:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}
.resource-act-link {
  color: var(--vc-accent);
  background: var(--vc-accent-wash-md);
}
.resource-act-link:hover:not(:disabled) {
  background: var(--vc-accent-wash-xl);
  color: var(--vc-accent-pressed);
}
.resource-act-sep {
  width: 1px;
  height: 14px;
  margin: 0 2px;
  background: #e5e7eb;
}
.resource-filter {
  width: min(200px, 42vw);
}
.resource-empty {
  padding: 36px 12px;
  text-align: center;
  font-size: 13px;
  color: #8b909a;
  border: 1px dashed #e5e7eb;
  border-radius: var(--vc-radius-card);
  background: #fafbfc;
}
.option-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(180px, 1fr));
  gap: 10px;
}
.option-card {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 4px;
  text-align: left;
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-card);
  background: #fff;
  padding: 12px 14px;
  min-height: 78px;
  font: inherit;
  cursor: pointer;
}
.option-card:hover:not(:disabled) {
  border-color: #c7d2fe;
}
.option-card.selected {
  border-color: var(--vc-accent);
  background: rgba(35, 99, 235, 0.04);
}
.option-card:disabled {
  cursor: not-allowed;
  opacity: 0.92;
}
.option-card-head {
  display: flex;
  align-items: center;
  gap: 6px;
  padding-right: 18px;
  min-width: 0;
}
.option-card-title {
  font-size: 13px;
  font-weight: 650;
  color: var(--vc-text-strong);
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.option-card-tag {
  flex-shrink: 0;
  font-size: 11px;
  line-height: 1;
  padding: 3px 6px;
  border-radius: var(--vc-radius-dense);
  color: #1d4ed8;
  background: #eff6ff;
}
.option-card-tag-managed {
  color: #047857;
  background: #ecfdf5;
}
.option-card-desc {
  font-size: 12px;
  line-height: 1.45;
  color: #8b909a;
}
.option-card-mark {
  position: absolute;
  top: 10px;
  right: 10px;
  width: 18px;
  height: 18px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: var(--vc-radius-pill);
  font-size: 11px;
  font-weight: 700;
  color: #9ca3af;
  background: #f3f4f6;
}
.option-card.selected .option-card-mark {
  color: #fff;
  background: var(--vc-accent);
}
.section-note {
  margin: 0;
  padding: 8px 10px;
  border-radius: var(--vc-radius-control);
  background: #f8fafc;
  font-size: 12px;
  line-height: 1.6;
  color: #6b7280;
}
.remote-binding-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.remote-binding-card {
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-card);
  background: #fff;
  overflow: hidden;
  box-shadow: 0 1px 0 rgba(17, 24, 39, 0.03);
}
.remote-binding-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 14px;
  background: linear-gradient(180deg, #fafbfc 0%, #f6f7f9 100%);
  border-bottom: 1px solid #eef0f3;
}
.remote-binding-head-main {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}
.remote-binding-index {
  flex-shrink: 0;
  width: 28px;
  height: 28px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: var(--vc-radius-dense);
  font-size: 11px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
  letter-spacing: 0.02em;
  color: var(--vc-accent);
  background: var(--vc-accent-wash-md);
}
.remote-binding-title-wrap {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.remote-binding-title {
  font-size: 13px;
  font-weight: 650;
  color: var(--vc-text-strong);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.remote-binding-meta {
  font-size: 12px;
  color: #8b909a;
  font-variant-numeric: tabular-nums;
}
.resource-act-danger {
  color: #b91c1c;
  background: #fef2f2;
}
.resource-act-danger:hover:not(:disabled) {
  color: #991b1b;
  background: #fee2e2;
}
.remote-binding-body {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 14px 16px 16px;
}
.remote-field :deep(.n-form-item-label) {
  font-size: 12px;
  font-weight: 600;
  color: #4b5563;
}
.remote-field :deep(.n-form-item-feedback-wrapper) {
  min-height: 8px;
}
.retrieval-panel {
  margin-top: 8px;
  padding: 12px 12px 10px;
  border: 1px solid #eef0f3;
  border-radius: var(--vc-radius-control);
  background: #fafbfc;
}
.retrieval-panel-head {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-bottom: 8px;
}
.retrieval-panel-titles {
  display: flex;
  align-items: center;
  gap: 8px;
}
.retrieval-group-title {
  margin: 0;
  font-size: 13px;
  font-weight: 650;
  color: var(--vc-text-strong);
}
.retrieval-optional-tag {
  font-size: 11px;
  font-weight: 600;
  line-height: 1;
  padding: 3px 6px;
  border-radius: var(--vc-radius-dense);
  color: #6b7280;
  background: #eef2f7;
}
.retrieval-group-hint {
  margin: 0;
  font-size: 12px;
  line-height: 1.5;
  color: #8b909a;
}
.retrieval-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  column-gap: 14px;
}
@media (max-width: 720px) {
  .retrieval-grid {
    grid-template-columns: 1fr;
  }
}
</style>