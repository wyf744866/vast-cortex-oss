import {
  OVERVIEW_CONNECTION_DISABLED_LABEL,
  OVERVIEW_CONNECTION_OK_LABEL,
  OVERVIEW_CONNECTION_OUTAGE_LABEL,
  OVERVIEW_CONNECTION_UNCONFIGURED_LABEL,
  OVERVIEW_CONNECTION_UNPROBED_LABEL,
  OVERVIEW_CONNECTION_UNVERIFIED_LABEL,
  PROBE_OUTAGE_STATUSES,
  PROBE_STATUS_LABEL,
  PROBE_STATUS_OK,
  PROBE_STATUS_TAG_TYPE,
  PROBE_STATUS_UNPROBED,
  PROBE_STATUS_UNVERIFIED,
  PROBE_TIME_EMPTY_LABEL,
  SUMMARY_STATUS_AVAILABLE,
  SUMMARY_STATUS_UNAVAILABLE,
  SUMMARY_UNAVAILABLE_LABEL,
  type ProbeTagType,
} from '@/constants/probe'
import ProbeExpandPanel from '@/components/ProbeExpandPanel.vue'
import { NTag, NTooltip } from 'naive-ui'
import { h, type VNode } from 'vue'

/** 管理面连接/模型共用的探活展示字段 */
export interface ProbeDisplayFields {
  probeStatus?: string | null
  probeMessage?: string | null
  probeSummary?: string | null
  summaryStatus?: string | null
  lastProbeAt?: string | null
  lastOkAt?: string | null
}

export type ProbeSummaryKind = 'datasets' | 'tools' | 'projects' | 'raw' | 'none' | 'unavailable'

/** 单条摘要资源（数据集 / 工具 / 项目） */
export type ProbeSummaryItem = {
  id?: string | null
  name: string
  documentCount?: number | null
  chunkCount?: number | null
  description?: string | null
  embeddingModel?: string | null
  /** Langfuse 所属组织 */
  organizationId?: string | null
  organizationName?: string | null
}

/** 解析后的探活摘要 */
export type ParsedProbeSummary = {
  kind: ProbeSummaryKind
  kindLabel: string
  total: number
  items: ProbeSummaryItem[]
  /** 单元格短文案，如「共 18 个数据集」 */
  shortLabel: string | null
}

export function normalizeProbeStatus(status: string | null | undefined): string {
  if (status == null || status === '') {
    return PROBE_STATUS_UNPROBED
  }
  return status
}

export function probeStatusLabel(status: string | null | undefined): string {
  const code = normalizeProbeStatus(status)
  const mapped = PROBE_STATUS_LABEL[code]
  if (mapped != null) {
    return mapped
  }
  return code
}

export function probeStatusTagType(status: string | null | undefined): ProbeTagType {
  const code = normalizeProbeStatus(status)
  const mapped = PROBE_STATUS_TAG_TYPE[code]
  if (mapped != null) {
    return mapped
  }
  return 'default'
}

/** ISO Instant → 本地短时间；无效则 — */
export function formatProbeAt(iso: string | null | undefined): string {
  if (iso == null || iso === '') {
    return PROBE_TIME_EMPTY_LABEL
  }
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) {
    return PROBE_TIME_EMPTY_LABEL
  }
  return date.toLocaleString()
}

/** 解析探活摘要 JSON；无摘要时 shortLabel 为 null */
export function parseProbeSummary(fields: ProbeDisplayFields): ParsedProbeSummary {
  const empty: ParsedProbeSummary = {
    kind: 'none',
    kindLabel: '',
    total: 0,
    items: [],
    shortLabel: null,
  }
  const summaryStatus = fields.summaryStatus
  if (summaryStatus === SUMMARY_STATUS_UNAVAILABLE) {
    return {
      kind: 'unavailable',
      kindLabel: '',
      total: 0,
      items: [],
      shortLabel: SUMMARY_UNAVAILABLE_LABEL,
    }
  }
  if (summaryStatus !== SUMMARY_STATUS_AVAILABLE) {
    return empty
  }
  if (fields.probeSummary == null || fields.probeSummary === '') {
    return {
      kind: 'unavailable',
      kindLabel: '',
      total: 0,
      items: [],
      shortLabel: SUMMARY_UNAVAILABLE_LABEL,
    }
  }
  return parseProbeSummaryPayload(fields.probeSummary)
}

function parseProbeSummaryPayload(raw: string): ParsedProbeSummary {
  try {
    const parsed = JSON.parse(raw) as Record<string, unknown>
    const total = typeof parsed.total === 'number' ? parsed.total : null
    if (Array.isArray(parsed.datasets)) {
      return buildNamedSummary('datasets', '数据集', total, parsed.datasets)
    }
    if (Array.isArray(parsed.tools)) {
      return buildNamedSummary('tools', '工具', total, parsed.tools)
    }
    if (Array.isArray(parsed.projects)) {
      return buildNamedSummary('projects', '项目', total, parsed.projects)
    }
  } catch {
    // 非 JSON
  }
  return {
    kind: 'raw',
    kindLabel: '',
    total: 0,
    items: [],
    shortLabel: raw,
  }
}

function buildNamedSummary(
  kind: ProbeSummaryKind,
  kindLabel: string,
  total: number | null,
  items: unknown[],
): ParsedProbeSummary {
  const parsedItems: ProbeSummaryItem[] = []
  for (const item of items) {
    if (item == null || typeof item !== 'object') {
      continue
    }
    const row = item as Record<string, unknown>
    const name = typeof row.name === 'string' ? row.name : ''
    if (name === '') {
      continue
    }
    parsedItems.push({
      id: typeof row.id === 'string' ? row.id : null,
      name,
      documentCount: readOptionalInt(row.documentCount ?? row.document_count),
      chunkCount: readOptionalInt(row.chunkCount ?? row.chunk_count),
      description: readOptionalString(row.description),
      embeddingModel: readOptionalString(row.embeddingModel ?? row.embedding_model),
      organizationId: readOptionalString(row.organizationId ?? row.organization_id),
      organizationName: readOrganizationName(row),
    })
  }
  const count = total != null ? total : parsedItems.length
  return {
    kind,
    kindLabel,
    total: count,
    items: parsedItems,
    shortLabel: `共 ${count} 个${kindLabel}`,
  }
}

function readOrganizationName(row: Record<string, unknown>): string | null {
  const flat = readOptionalString(row.organizationName ?? row.organization_name)
  if (flat != null) {
    return flat
  }
  const org = row.organization
  if (org != null && typeof org === 'object') {
    return readOptionalString((org as Record<string, unknown>).name)
  }
  return null
}

function readOptionalInt(value: unknown): number | null {
  if (typeof value === 'number' && Number.isFinite(value)) {
    return value
  }
  return null
}

function readOptionalString(value: unknown): string | null {
  if (typeof value === 'string' && value !== '') {
    return value
  }
  return null
}

/** 摘要展示文案；NONE 返回 null */
export function probeSummaryText(fields: ProbeDisplayFields): string | null {
  const parsed = parseProbeSummary(fields)
  if (parsed.kind === 'none') {
    return null
  }
  if (parsed.items.length === 0) {
    return parsed.shortLabel
  }
  const names: string[] = []
  for (const item of parsed.items) {
    names.push(item.name)
  }
  return `${parsed.shortLabel}：${names.join('、')}`
}

/** 列表探活列：仅状态 Tag（详情走行展开） */
export function renderProbeStatusCell(fields: ProbeDisplayFields): VNode {
  const status = normalizeProbeStatus(fields.probeStatus)
  const trigger = h(
    'span',
    { class: 'probe-status-trigger' },
    h(
      NTag,
      {
        size: 'small',
        bordered: false,
        type: probeStatusTagType(status),
      },
      () => probeStatusLabel(status),
    ),
  )
  const message = fields.probeMessage
  if (message == null || message === '') {
    return trigger
  }
  return h(
    NTooltip,
    { placement: 'top', style: { maxWidth: '360px' } },
    {
      trigger: () => trigger,
      default: () => message,
    },
  )
}

/** 行展开：探活详情与可用资源 */
export function renderProbeExpand(fields: ProbeDisplayFields): VNode {
  return h(ProbeExpandPanel, { fields })
}

export type OverviewConnectionTag = {
  type: ProbeTagType
  label: string
}

export type OverviewConnectionItem = {
  enabled: boolean
  probeStatus?: string | null
}

export type OverviewConnectionSummary = OverviewConnectionTag & {
  /** 次行说明：数量 / 探活概况 */
  detail: string
  total: number
  enabled: number
}

const OVERVIEW_DETAIL_LOADING = '加载中…'
const OVERVIEW_DETAIL_EMPTY = '尚未配置连接'
const OVERVIEW_DETAIL_ALL_DISABLED = '均未启用'
const OVERVIEW_DETAIL_OK = '探活正常'
const OVERVIEW_DETAIL_OUTAGE = '探活异常'
const OVERVIEW_DETAIL_UNVERIFIED = '未能验证'
const OVERVIEW_DETAIL_UNPROBED = '尚未探测'

/**
 * Overview 连接状态灯 + 数量摘要。
 * MCP 传入 treatUnverified=true，使 UNVERIFIED 与宕机配色/文案区分。
 */
export function overviewConnectionSummary(
  items: OverviewConnectionItem[],
  options?: { treatUnverified?: boolean; loading?: boolean },
): OverviewConnectionSummary {
  if (options?.loading === true) {
    return {
      type: 'default',
      label: '…',
      detail: OVERVIEW_DETAIL_LOADING,
      total: 0,
      enabled: 0,
    }
  }

  const total = items.length
  if (total === 0) {
    return {
      type: 'default',
      label: OVERVIEW_CONNECTION_UNCONFIGURED_LABEL,
      detail: OVERVIEW_DETAIL_EMPTY,
      total: 0,
      enabled: 0,
    }
  }

  const enabledRows: OverviewConnectionItem[] = []
  for (const item of items) {
    if (item.enabled) {
      enabledRows.push(item)
    }
  }
  const enabled = enabledRows.length
  if (enabled === 0) {
    return {
      type: 'warning',
      label: OVERVIEW_CONNECTION_DISABLED_LABEL,
      detail: `共 ${total} 条，${OVERVIEW_DETAIL_ALL_DISABLED}`,
      total,
      enabled: 0,
    }
  }

  let outageCount = 0
  let unverifiedCount = 0
  let unprobedCount = 0
  let okCount = 0
  for (const item of enabledRows) {
    const status = normalizeProbeStatus(item.probeStatus)
    if (PROBE_OUTAGE_STATUSES.has(status)) {
      outageCount += 1
    } else if (status === PROBE_STATUS_UNVERIFIED) {
      unverifiedCount += 1
    } else if (status === PROBE_STATUS_UNPROBED) {
      unprobedCount += 1
    } else if (status === PROBE_STATUS_OK) {
      okCount += 1
    }
  }

  const enabledLabel = total === enabled ? `启用 ${enabled}` : `启用 ${enabled}/${total}`

  if (outageCount > 0) {
    return {
      type: 'error',
      label: OVERVIEW_CONNECTION_OUTAGE_LABEL,
      detail: `${enabledLabel} · ${OVERVIEW_DETAIL_OUTAGE} ${outageCount}`,
      total,
      enabled,
    }
  }
  if (options?.treatUnverified === true && unverifiedCount > 0) {
    return {
      type: 'warning',
      label: OVERVIEW_CONNECTION_UNVERIFIED_LABEL,
      detail: `${enabledLabel} · ${OVERVIEW_DETAIL_UNVERIFIED} ${unverifiedCount}`,
      total,
      enabled,
    }
  }
  if (okCount > 0 && unprobedCount === 0 && unverifiedCount === 0) {
    return {
      type: 'success',
      label: OVERVIEW_CONNECTION_OK_LABEL,
      detail: `${enabledLabel} · ${OVERVIEW_DETAIL_OK}`,
      total,
      enabled,
    }
  }
  if (unprobedCount > 0 && okCount === 0) {
    return {
      type: 'info',
      label: OVERVIEW_CONNECTION_UNPROBED_LABEL,
      detail: `${enabledLabel} · ${OVERVIEW_DETAIL_UNPROBED}`,
      total,
      enabled,
    }
  }
  return {
    type: 'success',
    label: OVERVIEW_CONNECTION_OK_LABEL,
    detail: `${enabledLabel} · ${OVERVIEW_DETAIL_OK}`,
    total,
    enabled,
  }
}

/** @see overviewConnectionSummary */
export function overviewConnectionTag(
  items: OverviewConnectionItem[],
  options?: { treatUnverified?: boolean; loading?: boolean },
): OverviewConnectionTag {
  const summary = overviewConnectionSummary(items, options)
  return { type: summary.type, label: summary.label }
}
