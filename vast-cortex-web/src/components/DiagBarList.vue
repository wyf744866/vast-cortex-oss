<script setup lang="ts">
/** CSS 水平条形图条目：value 只用于按最大值等比取宽，展示文本由调用方给定。 */
export interface DiagBarItem {
  label: string
  value: number
  displayValue: string
  hint?: string
  /** 条形色调：success 绿 / danger 红，缺省主题蓝 */
  tone?: 'success' | 'danger'
}

const props = defineProps<{
  items: DiagBarItem[]
}>()

function barPercent(value: number, maxValue: number): number {
  if (maxValue <= 0 || value <= 0) {
    return 0
  }
  return Math.round((value / maxValue) * 100)
}

function maxValue(): number {
  let max = 0
  for (const item of props.items) {
    if (item.value > max) {
      max = item.value
    }
  }
  return max
}
</script>

<template>
  <div class="diag-bars">
    <div v-if="items.length === 0" class="diag-bars-empty">暂无数据</div>
    <div
      v-for="(item, index) in items"
      :key="`${item.label}-${index}`"
      class="diag-bar-row"
      :class="item.tone"
    >
      <div class="diag-bar-meta">
        <span class="diag-bar-label" :title="item.label">{{ item.label }}</span>
        <span class="diag-bar-value">
          {{ item.displayValue }}
          <span v-if="item.hint" class="diag-bar-hint">{{ item.hint }}</span>
        </span>
      </div>
      <div class="diag-bar-track">
        <div class="diag-bar-fill" :style="{ width: `${barPercent(item.value, maxValue())}%` }" />
      </div>
    </div>
  </div>
</template>

<style scoped>
.diag-bars {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.diag-bars-empty {
  font-size: 13px;
  color: #8b909a;
}
.diag-bar-row {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.diag-bar-meta {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 10px;
  min-width: 0;
}
.diag-bar-label {
  font-size: 13px;
  color: var(--vc-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  min-width: 0;
}
.diag-bar-value {
  font-size: 13px;
  font-weight: 600;
  color: var(--vc-text-strong);
  white-space: nowrap;
  flex-shrink: 0;
}
.diag-bar-hint {
  font-weight: 400;
  color: #8b909a;
  margin-left: 4px;
}
.diag-bar-track {
  height: 8px;
  border-radius: var(--vc-radius-dense);
  background: #f0f1f4;
  overflow: hidden;
}
.diag-bar-fill {
  height: 100%;
  border-radius: var(--vc-radius-dense);
  background: var(--vc-accent);
  min-width: 0;
}
.diag-bar-row.success .diag-bar-fill {
  background: #18a058;
}
.diag-bar-row.danger .diag-bar-fill {
  background: #d03050;
}
</style>
