<script setup lang="ts">
import { apiErrorMessage } from '@/api/http'
import { getKnowledgeQaScope, saveKnowledgeQaScope, type KnowledgeQaScopeView } from '@/api/knowledgeQa'
import { listCorpora } from '@/api/rag'
import DashboardPage from '@/components/DashboardPage.vue'
import DashboardPanel from '@/components/DashboardPanel.vue'
import { useAuthStore } from '@/stores/auth'
import type { RagCorpusDetail } from '@/types/admin'
import { NButton, NForm, NFormItem, NSpin, NSwitch, NTag, useMessage } from 'naive-ui'
import { computed, onMounted, ref } from 'vue'

const message = useMessage()
const auth = useAuthStore()

const loading = ref(true)
const saving = ref(false)
const corpora = ref<RagCorpusDetail[]>([])
const serverView = ref<KnowledgeQaScopeView | null>(null)

const autoManaged = ref(true)
const selectedCorpora = ref<string[]>([])

const canWrite = computed(() => auth.isAdminOrAbove)

const enabledCorpora = computed(() => {
  const list: RagCorpusDetail[] = []
  for (const c of corpora.value) {
    if (c.enabled) {
      list.push(c)
    }
  }
  return list
})

const corpusNameByKey = computed(() => {
  const map = new Map<string, string>()
  for (const c of corpora.value) {
    map.set(c.key, c.displayName)
  }
  return map
})

const effectivePreview = computed(() => {
  const out = new Set<string>()
  for (const key of selectedCorpora.value) {
    if (enabledCorpora.value.some((c) => c.key === key)) {
      out.add(key)
    }
  }
  if (autoManaged.value) {
    for (const c of enabledCorpora.value) {
      if (c.origin === 'MANAGED') {
        out.add(c.key)
      }
    }
  }
  return [...out]
})

const effectivePreviewLabels = computed(() =>
  effectivePreview.value.map((key) => {
    const name = corpusNameByKey.value.get(key)
    return name != null && name !== '' ? `${name}（${key}）` : key
  }),
)

function isCorpusSelected(key: string): boolean {
  return selectedCorpora.value.includes(key)
}

function toggleCorpus(key: string): void {
  if (selectedCorpora.value.includes(key)) {
    selectedCorpora.value = selectedCorpora.value.filter((k) => k !== key)
    return
  }
  selectedCorpora.value = [...selectedCorpora.value, key]
}

function applyView(view: KnowledgeQaScopeView): void {
  serverView.value = view
  autoManaged.value = view.autoManaged
  selectedCorpora.value = [...(view.corpora ?? [])]
}

async function load(): Promise<void> {
  loading.value = true
  try {
    const [corpusRows, scopeView] = await Promise.all([listCorpora(), getKnowledgeQaScope()])
    corpora.value = corpusRows
    applyView(scopeView)
  } catch (err) {
    message.error(apiErrorMessage(err, '加载检索范围失败'))
  } finally {
    loading.value = false
  }
}

async function onSave(): Promise<void> {
  if (!canWrite.value) {
    return
  }
  saving.value = true
  try {
    const view = await saveKnowledgeQaScope({
      autoManaged: autoManaged.value,
      corpora: [...selectedCorpora.value],
    })
    applyView(view)
    message.success('已保存')
  } catch (err) {
    message.error(apiErrorMessage(err, '保存失败'))
  } finally {
    saving.value = false
  }
}

onMounted(() => {
  void load()
})
</script>

<template>
  <DashboardPage
    title="知识检索"
    description="配置测一测 knowledge-qa 的检索范围；不影响编排 Agent 快照。"
  >
    <DashboardPanel title="检索范围">
      <template v-if="serverView?.defaulted === true" #extra>
        <NTag size="small" :bordered="false">当前为系统缺省</NTag>
      </template>

      <NSpin :show="loading">
      <NForm label-placement="top" :disabled="loading || saving || !canWrite">
        <NFormItem :show-label="false">
          <div class="auto-managed-block">
            <div class="auto-managed-row">
              <span class="auto-managed-label">自动纳入 MANAGED 场景库</span>
              <NSwitch v-model:value="autoManaged" :disabled="!canWrite" />
            </div>
            <p class="section-note">
              开启后，除下方勾选的语料外，所有已启用的 MANAGED 场景库也会进入测一测检索范围。
            </p>
          </div>
        </NFormItem>

        <div class="resource-toolbar">
          <span class="resource-summary-pill">已选 {{ selectedCorpora.length }} 个显式语料</span>
          <div class="resource-actions">
            <button type="button" class="resource-act" :disabled="!canWrite || saving" @click="selectedCorpora = []">
              清空
            </button>
          </div>
        </div>

        <div v-if="enabledCorpora.length === 0" class="resource-empty">暂无已启用的场景库</div>
        <div v-else class="option-grid">
          <button
            v-for="c in enabledCorpora"
            :key="c.key"
            type="button"
            class="option-card"
            :class="{ selected: isCorpusSelected(c.key) }"
            :disabled="!canWrite || saving"
            @click="toggleCorpus(c.key)"
          >
            <div class="option-card-head">
              <div class="option-card-title" :title="c.displayName">{{ c.displayName }}</div>
              <span
                class="option-card-tag"
                :class="{ 'option-card-tag-managed': c.origin === 'MANAGED' }"
              >{{ c.origin }}</span>
            </div>
            <div class="option-card-desc">{{ c.key }}</div>
            <span class="option-card-mark" aria-hidden="true">
              {{ isCorpusSelected(c.key) ? '✓' : '+' }}
            </span>
          </button>
        </div>

        <div class="preview-block">
          <p class="preview-title">生效范围预览（{{ effectivePreview.length }}）</p>
          <p v-if="effectivePreview.length === 0" class="section-note">当前没有任何 enabled 语料进入范围。</p>
          <ul v-else class="preview-list">
            <li v-for="label in effectivePreviewLabels" :key="label">{{ label }}</li>
          </ul>
          <p v-if="serverView !== null && !serverView.defaulted" class="section-note preview-hint">
            保存后将对之后 load knowledge-qa 的测一测会话生效；已开会话不受影响。
          </p>
        </div>

        <div class="panel-footer">
          <NButton type="primary" :loading="saving" :disabled="loading || !canWrite" @click="onSave">
            保存范围
          </NButton>
          <span v-if="!canWrite" class="read-only-hint">只读：需要 admin 或 superadmin 才能修改</span>
        </div>
      </NForm>
      </NSpin>
    </DashboardPanel>
  </DashboardPage>
</template>

<style scoped>
.auto-managed-block {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
}
.auto-managed-row {
  display: flex;
  align-items: center;
  gap: 12px;
  min-height: 22px;
}
.auto-managed-label {
  font-size: 14px;
  line-height: 22px;
  color: var(--vc-text-strong, #111827);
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
.resource-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin: 12px 0;
}
.resource-summary-pill {
  font-size: 12px;
  font-weight: 600;
  color: #6b7280;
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
  cursor: default;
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
.preview-block {
  margin-top: 20px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.preview-title {
  margin: 0;
  font-size: 13px;
  font-weight: 650;
  color: var(--vc-text-strong);
}
.preview-list {
  margin: 0;
  padding-left: 18px;
  font-size: 13px;
  line-height: 1.7;
  color: #4b5563;
}
.preview-hint {
  margin-top: 4px;
}
.panel-footer {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin-top: 20px;
}
.read-only-hint {
  font-size: 12px;
  color: #8b909a;
}
</style>