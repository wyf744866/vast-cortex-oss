<script setup lang="ts">
import { apiErrorMessage } from '@/api/http'
import { getSkillDetail } from '@/api/skills'
import { highlightReady, renderAssistantMarkdown } from '@/agents/renderMarkdown'
import DashboardPage from '@/components/DashboardPage.vue'
import DashboardPanel from '@/components/DashboardPanel.vue'
import type { SkillDetail } from '@/types/admin'
import { NButton, NEmpty, NSpin, NTabPane, NTabs, NTag, useMessage } from 'naive-ui'
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'

const SKILL_MD_KEY = 'SKILL.md'

const message = useMessage()
const route = useRoute()
const router = useRouter()

const detail = ref<SkillDetail | null>(null)
const loading = ref(false)
const selectedPath = ref(SKILL_MD_KEY)
const activeTab = ref<'content' | 'metadata'>('content')

const skillName = computed(() => {
  const raw = route.params.name
  return typeof raw === 'string' ? raw : ''
})

const pageTitle = computed(() => detail.value?.name || skillName.value || 'Skill 详情')

const pageDescription = computed(() => {
  if (detail.value?.description) {
    return detail.value.description
  }
  if (skillName.value !== '') {
    return `查看「${skillName.value}」的 SKILL.md 与附属资源（只读）。`
  }
  return '查看 Skill 详情（只读）。'
})

const fileEntries = computed(() => {
  const d = detail.value
  if (d == null) {
    return [] as Array<{ path: string; content: string }>
  }
  const resources = d.resources ?? {}
  return [
    { path: SKILL_MD_KEY, content: d.skillMarkdown ?? '' },
    ...Object.keys(resources)
      .sort()
      .map((path) => ({ path, content: resources[path] ?? '' })),
  ]
})

const selectedContent = computed(() => {
  const hit = fileEntries.value.find((e) => e.path === selectedPath.value)
  return hit?.content ?? ''
})

const renderedHtml = computed(() => {
  void highlightReady.value
  const path = selectedPath.value
  const content = selectedContent.value
  if (content === '') {
    return ''
  }
  if (isMarkdownPath(path)) {
    return renderAssistantMarkdown(content)
  }
  return renderAssistantMarkdown('```text\n' + content + '\n```')
})

const metadataJson = computed(() => {
  if (detail.value?.metadata == null) {
    return '{}'
  }
  try {
    return JSON.stringify(detail.value.metadata, null, 2)
  } catch {
    return String(detail.value.metadata)
  }
})

const requiredTools = computed(() => readStringList(detail.value?.metadata, 'requiredTools'))
const knowledgeCorpora = computed(() => readStringList(detail.value?.metadata, 'knowledgeCorpora'))
const maxCapability = computed(() => {
  const raw = metadataString(detail.value?.metadata, 'maxCapability')
  if (raw == null || raw === '') {
    return '—'
  }
  if (raw === 'read') {
    return '只读'
  }
  if (raw === 'write') {
    return '可写'
  }
  return raw
})

function isMarkdownPath(path: string): boolean {
  return path === SKILL_MD_KEY || path.endsWith('.md')
}

function metadataString(
  metadata: Record<string, unknown> | undefined,
  key: string,
): string | undefined {
  const raw = metadata?.[key]
  return typeof raw === 'string' && raw !== '' ? raw : undefined
}

function readStringList(metadata: Record<string, unknown> | undefined, key: string): string[] {
  if (metadata == null) {
    return []
  }
  const raw = metadata[key]
  if (!Array.isArray(raw)) {
    return []
  }
  const out: string[] = []
  for (const item of raw) {
    if (typeof item === 'string' && item !== '') {
      out.push(item)
    }
  }
  return out
}

async function loadDetail(name: string): Promise<void> {
  if (name === '') {
    detail.value = null
    return
  }
  loading.value = true
  try {
    detail.value = await getSkillDetail(name)
    selectedPath.value = SKILL_MD_KEY
    activeTab.value = 'content'
  } catch (err) {
    detail.value = null
    message.error(apiErrorMessage(err, '加载 Skill 详情失败'))
  } finally {
    loading.value = false
  }
}

function backToList(): void {
  void router.push({ name: 'skills' })
}

async function refreshDetail(): Promise<void> {
  if (skillName.value === '') {
    return
  }
  await loadDetail(skillName.value)
}

watch(
  skillName,
  (name) => {
    void loadDetail(name)
  },
  { immediate: true },
)
</script>

<template>
  <DashboardPage :title="pageTitle" :description="pageDescription">
    <template #actions>
      <div class="actions-row">
        <NButton secondary @click="backToList">返回列表</NButton>
        <NButton secondary type="primary" :loading="loading" @click="refreshDetail">刷新</NButton>
      </div>
    </template>

    <NSpin :show="loading">
      <template v-if="detail != null">
        <DashboardPanel title="概览" class="meta-panel">
          <div class="meta-grid">
            <div class="meta-item">
              <span class="meta-label">来源</span>
              <NTag size="small" :type="detail.source === 'bundled' ? 'info' : 'success'">
                {{ detail.source }}
              </NTag>
            </div>
            <div class="meta-item">
              <span class="meta-label">启用</span>
              <span>{{ detail.enabled ? '是' : '否' }}</span>
            </div>
            <div class="meta-item">
              <span class="meta-label">权限级别</span>
              <span>{{ maxCapability }}</span>
            </div>
            <div class="meta-item meta-item-wide">
              <span class="meta-label">绑定工具</span>
              <div v-if="requiredTools.length > 0" class="tag-group">
                <NTag v-for="tool in requiredTools" :key="tool" size="small" :bordered="false">
                  {{ tool }}
                </NTag>
              </div>
              <span v-else class="muted">—</span>
            </div>
            <div class="meta-item meta-item-wide">
              <span class="meta-label">知识库</span>
              <div v-if="knowledgeCorpora.length > 0" class="tag-group">
                <NTag v-for="key in knowledgeCorpora" :key="key" size="small" :bordered="false">
                  {{ key }}
                </NTag>
              </div>
              <span v-else class="muted">—</span>
            </div>
          </div>
        </DashboardPanel>

        <DashboardPanel title="内容" :padded="false">
          <NTabs v-model:value="activeTab" type="line" class="detail-tabs">
            <NTabPane name="content" tab="文件">
              <div class="content-layout">
                <aside class="file-list" aria-label="Skill 文件列表">
                  <button
                    v-for="entry in fileEntries"
                    :key="entry.path"
                    type="button"
                    class="file-item"
                    :class="{ active: selectedPath === entry.path }"
                    @click="selectedPath = entry.path"
                  >
                    {{ entry.path }}
                  </button>
                </aside>
                <div class="file-preview">
                  <div class="file-path">{{ selectedPath }}</div>
                  <div
                    v-if="renderedHtml !== ''"
                    class="markdown-body"
                    v-html="renderedHtml"
                  />
                  <NEmpty v-else description="文件内容为空" />
                </div>
              </div>
            </NTabPane>
            <NTabPane name="metadata" tab="元数据">
              <pre class="metadata-json">{{ metadataJson }}</pre>
            </NTabPane>
          </NTabs>
        </DashboardPanel>
      </template>
      <DashboardPanel v-else-if="!loading">
        <NEmpty description="未找到 Skill" />
        <div class="empty-actions">
          <NButton @click="backToList">返回列表</NButton>
        </div>
      </DashboardPanel>
    </NSpin>
  </DashboardPage>
</template>

<style scoped>
.actions-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.meta-panel {
  margin-bottom: 16px;
}

.meta-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(180px, 1fr));
  gap: 12px 20px;
}

.meta-item {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.meta-item-wide {
  grid-column: 1 / -1;
}

.meta-label {
  color: var(--n-text-color-3);
  font-size: 12px;
}

.tag-group {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.muted {
  color: var(--n-text-color-3);
}

.detail-tabs {
  padding: 0 16px 16px;
}

.content-layout {
  display: grid;
  grid-template-columns: 200px minmax(0, 1fr);
  gap: 12px;
  min-height: 420px;
}

.file-list {
  border: 1px solid var(--n-border-color);
  border-radius: 8px;
  padding: 8px;
  overflow: auto;
  max-height: 640px;
}

.file-item {
  display: block;
  width: 100%;
  text-align: left;
  border: 0;
  background: transparent;
  border-radius: 6px;
  padding: 8px 10px;
  cursor: pointer;
  color: inherit;
  font: inherit;
}

.file-item:hover {
  background: var(--n-action-color);
}

.file-item.active {
  background: var(--n-primary-color-hover);
  color: var(--n-base-color);
}

.file-preview {
  border: 1px solid var(--n-border-color);
  border-radius: 8px;
  padding: 12px 16px;
  overflow: auto;
  max-height: 640px;
}

.file-path {
  margin-bottom: 10px;
  font-size: 12px;
  color: var(--n-text-color-3);
}

.markdown-body {
  line-height: 1.6;
  word-break: break-word;
}

.markdown-body :deep(pre) {
  overflow: auto;
}

.metadata-json {
  margin: 0;
  padding: 12px 4px 4px;
  white-space: pre-wrap;
  word-break: break-word;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 12px;
  line-height: 1.5;
}

.empty-actions {
  margin-top: 12px;
  display: flex;
  justify-content: center;
}

@media (max-width: 900px) {
  .content-layout {
    grid-template-columns: 1fr;
  }

  .file-list {
    max-height: 160px;
  }
}
</style>
