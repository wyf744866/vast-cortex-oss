<script setup lang="ts">
import { formatToken, type UsageTrendPoint } from '@/api/usage'
import { NButton, NEmpty } from 'naive-ui'
import { computed, ref } from 'vue'

const METRIC_CALLS = 'calls'
const METRIC_TOKENS = 'tokens'
const CHART_WIDTH = 720
const CHART_HEIGHT = 240
const PAD_LEFT = 44
const PAD_RIGHT = 16
const PAD_TOP = 16
const PAD_BOTTOM = 36
const GRID_LINES = 4

const props = defineProps<{
  points: UsageTrendPoint[]
  showGateway: boolean
}>()

const metric = ref<'calls' | 'tokens'>(METRIC_CALLS)
const hoverIndex = ref<number | null>(null)

const plotWidth = CHART_WIDTH - PAD_LEFT - PAD_RIGHT
const plotHeight = CHART_HEIGHT - PAD_TOP - PAD_BOTTOM

function seriesValue(point: UsageTrendPoint, series: 'gateway' | 'agent'): number {
  if (metric.value === METRIC_TOKENS) {
    const tokens = series === 'gateway' ? point.gatewayTokens : point.agentTokens
    return tokens == null ? 0 : tokens
  }
  return series === 'gateway' ? point.gatewayCalls : point.agentRuns
}

function rawMaxValue(): number {
  let max = 0
  for (const point of props.points) {
    if (props.showGateway) {
      max = Math.max(max, seriesValue(point, 'gateway'))
    }
    max = Math.max(max, seriesValue(point, 'agent'))
  }
  return max
}

function niceStep(rawStep: number): number {
  if (rawStep <= 1) {
    return 1
  }
  const magnitude = 10 ** Math.floor(Math.log10(rawStep))
  const residual = rawStep / magnitude
  if (residual <= 1) {
    return magnitude
  }
  if (residual <= 2) {
    return 2 * magnitude
  }
  if (residual <= 5) {
    return 5 * magnitude
  }
  return 10 * magnitude
}

function buildTicks(rawMax: number): number[] {
  const max = Math.max(1, Math.ceil(rawMax))
  if (max <= GRID_LINES) {
    const ticks: number[] = []
    for (let value = 0; value <= max; value += 1) {
      ticks.push(value)
    }
    return ticks
  }
  const step = niceStep(max / GRID_LINES)
  const niceMax = Math.ceil(max / step) * step
  const ticks: number[] = []
  for (let value = 0; value <= niceMax; value += step) {
    if (ticks.length === 0 || value > ticks[ticks.length - 1]) {
      ticks.push(value)
    }
  }
  return ticks
}

const axisTicks = computed(() => buildTicks(rawMaxValue()))

const maxValue = computed(() => {
  const ticks = axisTicks.value
  return ticks[ticks.length - 1] ?? 1
})

function xAt(index: number): number {
  if (props.points.length <= 1) {
    return PAD_LEFT + plotWidth / 2
  }
  return PAD_LEFT + (index / (props.points.length - 1)) * plotWidth
}

function yAt(value: number): number {
  return PAD_TOP + plotHeight - (value / maxValue.value) * plotHeight
}

function linePath(series: 'gateway' | 'agent'): string {
  if (props.points.length === 0) {
    return ''
  }
  return props.points
    .map((point, index) => {
      const command = index === 0 ? 'M' : 'L'
      return `${command}${xAt(index).toFixed(1)},${yAt(seriesValue(point, series)).toFixed(1)}`
    })
    .join(' ')
}

function areaPath(series: 'gateway' | 'agent'): string {
  if (props.points.length === 0) {
    return ''
  }
  const baseline = PAD_TOP + plotHeight
  const start = `M${xAt(0).toFixed(1)},${baseline.toFixed(1)}`
  const line = props.points
    .map((point, index) => `L${xAt(index).toFixed(1)},${yAt(seriesValue(point, series)).toFixed(1)}`)
    .join(' ')
  const end = `L${xAt(props.points.length - 1).toFixed(1)},${baseline.toFixed(1)} Z`
  return `${start} ${line} ${end}`
}

const gridYs = computed(() => {
  const rows: Array<{ y: number; label: string }> = []
  const ticks = axisTicks.value
  for (let i = ticks.length - 1; i >= 0; i -= 1) {
    const value = ticks[i]
    rows.push({
      y: yAt(value),
      label: metric.value === METRIC_TOKENS ? formatToken(value) : String(value),
    })
  }
  return rows
})

const hoverPoint = computed(() => {
  if (hoverIndex.value == null) {
    return null
  }
  return props.points[hoverIndex.value] ?? null
})

function onMove(event: MouseEvent): void {
  const svg = event.currentTarget
  if (!(svg instanceof SVGSVGElement) || props.points.length === 0) {
    return
  }
  const rect = svg.getBoundingClientRect()
  const ratio = (event.clientX - rect.left) / rect.width
  const x = ratio * CHART_WIDTH
  let nearest = 0
  let best = Number.POSITIVE_INFINITY
  for (let i = 0; i < props.points.length; i += 1) {
    const distance = Math.abs(xAt(i) - x)
    if (distance < best) {
      best = distance
      nearest = i
    }
  }
  hoverIndex.value = nearest
}

function onLeave(): void {
  hoverIndex.value = null
}

function dayLabel(day: string): string {
  if (day.length >= 10) {
    return day.slice(5)
  }
  return day
}
</script>

<template>
  <div class="trend-chart">
    <div class="trend-head">
      <div class="trend-legend">
        <span v-if="showGateway" class="legend-item">
          <i class="legend-swatch legend-gateway" />
          网关调用
        </span>
        <span class="legend-item">
          <i class="legend-swatch legend-agent" />
          Agent Run
        </span>
      </div>
      <div class="trend-toggle">
        <NButton
          size="tiny"
          :type="metric === METRIC_CALLS ? 'primary' : 'default'"
          @click="metric = METRIC_CALLS"
        >
          调用量
        </NButton>
        <NButton
          size="tiny"
          :type="metric === METRIC_TOKENS ? 'primary' : 'default'"
          @click="metric = METRIC_TOKENS"
        >
          Token
        </NButton>
      </div>
    </div>

    <NEmpty v-if="points.length === 0" description="暂无趋势数据" size="small" />
    <div v-else class="trend-body">
      <svg
        class="trend-svg"
        :viewBox="`0 0 ${CHART_WIDTH} ${CHART_HEIGHT}`"
        role="img"
        aria-label="按天趋势"
        @mousemove="onMove"
        @mouseleave="onLeave"
      >
        <g v-for="row in gridYs" :key="row.label">
          <line
            :x1="PAD_LEFT"
            :x2="CHART_WIDTH - PAD_RIGHT"
            :y1="row.y"
            :y2="row.y"
            class="trend-grid"
          />
          <text :x="PAD_LEFT - 8" :y="row.y + 4" class="trend-axis" text-anchor="end">
            {{ row.label }}
          </text>
        </g>
        <path v-if="showGateway" :d="areaPath('gateway')" class="trend-area trend-area-gateway" />
        <path :d="areaPath('agent')" class="trend-area trend-area-agent" />
        <path v-if="showGateway" :d="linePath('gateway')" class="trend-line trend-line-gateway" />
        <path :d="linePath('agent')" class="trend-line trend-line-agent" />
        <g v-for="(point, index) in points" :key="point.day">
          <circle
            v-if="showGateway"
            :cx="xAt(index)"
            :cy="yAt(seriesValue(point, 'gateway'))"
            r="3"
            class="trend-dot trend-dot-gateway"
          />
          <circle
            :cx="xAt(index)"
            :cy="yAt(seriesValue(point, 'agent'))"
            r="3"
            class="trend-dot trend-dot-agent"
          />
          <text
            :x="xAt(index)"
            :y="CHART_HEIGHT - 12"
            class="trend-axis"
            text-anchor="middle"
          >
            {{ dayLabel(point.day) }}
          </text>
        </g>
        <line
          v-if="hoverIndex != null"
          :x1="xAt(hoverIndex)"
          :x2="xAt(hoverIndex)"
          :y1="PAD_TOP"
          :y2="PAD_TOP + plotHeight"
          class="trend-hover"
        />
      </svg>
      <div v-if="hoverPoint != null" class="trend-tooltip">
        <div class="trend-tooltip-day">{{ hoverPoint.day }}</div>
        <div v-if="showGateway">网关调用 {{ hoverPoint.gatewayCalls }}</div>
        <div>Agent Run {{ hoverPoint.agentRuns }}</div>
        <div v-if="showGateway">网关 Token {{ formatToken(hoverPoint.gatewayTokens) }}</div>
        <div>Agent Token {{ formatToken(hoverPoint.agentTokens) }}</div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.trend-chart {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.trend-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.trend-legend {
  display: flex;
  gap: 14px;
  font-size: 12px;
  color: #6b7280;
}
.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.legend-swatch {
  width: 10px;
  height: 10px;
  border-radius: 999px;
  display: inline-block;
}
.legend-gateway {
  background: #3b82f6;
}
.legend-agent {
  background: #f59e0b;
}
.trend-toggle {
  display: flex;
  gap: 6px;
}
.trend-body {
  position: relative;
}
.trend-svg {
  width: 100%;
  height: auto;
  display: block;
}
.trend-grid {
  stroke: #eef0f3;
  stroke-width: 1;
}
.trend-axis {
  fill: #8b909a;
  font-size: 11px;
}
.trend-area-gateway {
  fill: rgba(59, 130, 246, 0.16);
}
.trend-area-agent {
  fill: rgba(245, 158, 11, 0.16);
}
.trend-line {
  fill: none;
  stroke-width: 2;
}
.trend-line-gateway {
  stroke: #3b82f6;
}
.trend-line-agent {
  stroke: #f59e0b;
}
.trend-dot-gateway {
  fill: #3b82f6;
}
.trend-dot-agent {
  fill: #f59e0b;
}
.trend-hover {
  stroke: #cbd5e1;
  stroke-dasharray: 3 3;
}
.trend-tooltip {
  position: absolute;
  top: 8px;
  right: 8px;
  background: #fff;
  border: 1px solid #e6e8ec;
  border-radius: 8px;
  padding: 8px 10px;
  font-size: 12px;
  line-height: 1.5;
  color: #374151;
  box-shadow: 0 4px 12px rgba(15, 23, 42, 0.08);
  font-variant-numeric: tabular-nums;
}
.trend-tooltip-day {
  font-weight: 650;
  color: #111827;
}
</style>
