<script setup lang="ts">
import DOMPurify from 'dompurify'
import { computed, onMounted, shallowRef } from 'vue'

const props = defineProps<{
  src: string
  tar: string
}>()

type Hljs = typeof import('@/agents/highlight').default

const hljsRef = shallowRef<Hljs | null>(null)

// 高亮是增强能力：动态加载 highlight 子集（不打进首屏），失败降级为纯文本
onMounted(() => {
  void import('@/agents/highlight')
    .then((mod) => {
      hljsRef.value = mod.default
    })
    .catch(() => {
      hljsRef.value = null
    })
})

function escapeHtml(value: string): string {
  return value.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
}

function renderSql(ddl: string): string {
  if (ddl.trim() === '') {
    return '<span class="ddl-empty">（空）</span>'
  }
  const hljs = hljsRef.value
  if (hljs == null) {
    return DOMPurify.sanitize(escapeHtml(ddl))
  }
  return DOMPurify.sanitize(hljs.highlight(ddl, { language: 'sql', ignoreIllegals: true }).value)
}

const srcHtml = computed(() => renderSql(props.src))
const tarHtml = computed(() => renderSql(props.tar))
</script>

<template>
  <div class="ddl-compare">
    <div class="ddl-pane">
      <div class="ddl-pane-title">源 DDL</div>
      <pre class="ddl-pane-body"><code class="hljs" v-html="srcHtml" /></pre>
    </div>
    <div class="ddl-pane">
      <div class="ddl-pane-title">目标 DDL</div>
      <pre class="ddl-pane-body"><code class="hljs" v-html="tarHtml" /></pre>
    </div>
  </div>
</template>

<style scoped>
.ddl-compare {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}
.ddl-pane {
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-control);
  overflow: hidden;
  min-width: 0;
  background: #fafbfc;
}
.ddl-pane-title {
  padding: 8px 12px;
  font-size: 12px;
  font-weight: 650;
  color: #8b909a;
  border-bottom: 1px solid #eef0f3;
  background: #fafbfc;
}
.ddl-pane-body {
  margin: 0;
  padding: 12px;
  max-height: 360px;
  overflow: auto;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-all;
}
.ddl-pane-body :deep(code.hljs) {
  background: transparent;
  padding: 0;
}
.ddl-empty {
  color: #b7bcc5;
}
@media (max-width: 900px) {
  .ddl-compare {
    grid-template-columns: 1fr;
  }
}
</style>
