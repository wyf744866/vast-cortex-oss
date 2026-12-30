<script setup lang="ts">
import { formatToken, type UsageRankItem } from '@/api/usage'
import { NEmpty } from 'naive-ui'
import { computed } from 'vue'

const props = defineProps<{
  items: UsageRankItem[]
  emptyText?: string
}>()

function itemCount(item: UsageRankItem): number {
  if (item.calls != null) {
    return item.calls
  }
  if (item.runs != null) {
    return item.runs
  }
  return 0
}

const maxCount = computed(() => {
  let max = 0
  for (const item of props.items) {
    max = Math.max(max, itemCount(item))
  }
  return max
})

function barWidth(item: UsageRankItem): string {
  if (maxCount.value <= 0) {
    return '0%'
  }
  return `${Math.max(4, Math.round((itemCount(item) / maxCount.value) * 100))}%`
}

function displayName(item: UsageRankItem): string {
  if (item.name == null || item.name === '') {
    return '—'
  }
  return item.name
}

function successRateText(rate: number | null | undefined): string {
  if (rate == null) {
    return '—'
  }
  return `${Math.round(rate * 1000) / 10}%`
}

function latencyText(value: number | null | undefined): string {
  if (value == null) {
    return '—'
  }
  return `${Math.round(value)} ms`
}
</script>

<template>
  <NEmpty v-if="items.length === 0" :description="emptyText ?? '暂无排行'" size="small" />
  <div v-else class="rank-list">
    <div
      v-for="(item, index) in items"
      :key="`${item.agentId ?? item.name ?? 'rank'}-${index}`"
      class="rank-row"
    >
      <div class="rank-main">
        <div class="rank-name" :title="displayName(item)">{{ displayName(item) }}</div>
        <div v-if="item.resolvedModel" class="rank-sub">{{ item.resolvedModel }}</div>
        <div class="rank-track">
          <div class="rank-fill" :style="{ width: barWidth(item) }" />
        </div>
      </div>
      <div class="rank-metrics">
        <span>{{ itemCount(item) }}</span>
        <span>{{ successRateText(item.successRate) }}</span>
        <span>{{ formatToken(item.totalTokens) }}</span>
        <span>{{ latencyText(item.avgLatencyMs) }}</span>
      </div>
    </div>
  </div>
</template>

<style scoped>
.rank-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.rank-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 12px;
  align-items: center;
}
.rank-main {
  min-width: 0;
}
.rank-name {
  font-size: 13px;
  font-weight: 650;
  color: #111827;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.rank-sub {
  margin-top: 2px;
  font-size: 12px;
  color: #8b909a;
}
.rank-track {
  margin-top: 6px;
  height: 6px;
  border-radius: 999px;
  background: #f3f4f6;
  overflow: hidden;
}
.rank-fill {
  height: 100%;
  border-radius: 999px;
  background: #3b82f6;
}
.rank-metrics {
  display: grid;
  grid-template-columns: 48px 52px 56px 64px;
  gap: 8px;
  font-size: 12px;
  color: #4b5563;
  text-align: right;
  font-variant-numeric: tabular-nums;
}
@media (max-width: 640px) {
  .rank-row {
    grid-template-columns: 1fr;
  }
  .rank-metrics {
    justify-content: start;
    text-align: left;
  }
}
</style>
