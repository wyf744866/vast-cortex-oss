<script setup lang="ts">
import { computed, ref } from 'vue'

/** 超过该字数才显示折叠按钮；短文本直接全显 */
const COLLAPSE_CHAR_THRESHOLD = 40
/** 折叠态最多展示约 2 行 */
const COLLAPSED_MAX_LINES = 2
const LINE_HEIGHT_EM = 1.6

const props = defineProps<{
  text: string
}>()

const expanded = ref(false)

const needsCollapse = computed(() => props.text.length > COLLAPSE_CHAR_THRESHOLD)

const collapsed = computed(() => needsCollapse.value && !expanded.value)

function toggle(): void {
  expanded.value = !expanded.value
}
</script>

<template>
  <div class="diag-note-preview">
    <pre
      class="diag-note-pre"
      :class="{ 'is-collapsed': collapsed }"
      :style="collapsed ? { maxHeight: `calc(${LINE_HEIGHT_EM}em * ${COLLAPSED_MAX_LINES})` } : undefined"
    >{{ text }}</pre>
    <button v-if="needsCollapse" type="button" class="diag-note-toggle" @click="toggle">
      {{ expanded ? '收起' : '展开全文' }}
    </button>
  </div>
</template>

<style scoped>
.diag-note-preview {
  min-width: 0;
  flex: 1;
}
.diag-note-pre {
  margin: 0;
  padding: 8px 10px;
  border: 1px solid #eef0f3;
  border-radius: var(--vc-radius-control);
  background: #fafbfc;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-all;
  max-height: 240px;
  overflow: auto;
}
.diag-note-pre.is-collapsed {
  overflow: hidden;
  position: relative;
}
.diag-note-pre.is-collapsed::after {
  content: '';
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  height: 28px;
  background: linear-gradient(180deg, rgba(250, 251, 252, 0) 0%, #fafbfc 100%);
  pointer-events: none;
}
.diag-note-toggle {
  margin-top: 4px;
  padding: 0;
  border: 0;
  background: none;
  font: inherit;
  font-size: 12px;
  font-weight: 600;
  color: var(--vc-info);
  cursor: pointer;
}
.diag-note-toggle:hover {
  text-decoration: underline;
}
</style>
