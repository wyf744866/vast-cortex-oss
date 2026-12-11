/** 探活连通状态（与后端 ProbeStatus 对齐） */
export const PROBE_STATUS_UNPROBED = 'UNPROBED'
export const PROBE_STATUS_OK = 'OK'
export const PROBE_STATUS_AUTH_FAILED = 'AUTH_FAILED'
export const PROBE_STATUS_UNREACHABLE = 'UNREACHABLE'
export const PROBE_STATUS_BAD_RESPONSE = 'BAD_RESPONSE'
export const PROBE_STATUS_UNVERIFIED = 'UNVERIFIED'

/** 摘要可用性（与后端 SummaryStatus 对齐） */
export const SUMMARY_STATUS_NONE = 'NONE'
export const SUMMARY_STATUS_AVAILABLE = 'AVAILABLE'
export const SUMMARY_STATUS_UNAVAILABLE = 'UNAVAILABLE'

/** 摘要取不到时的显式文案（不得用空白冒充） */
export const SUMMARY_UNAVAILABLE_LABEL = '摘要不可用'

/** 列表操作：手动触发异步探活 */
export const PROBE_REFRESH_ACTION_LABEL = '刷新'

/** 触发探活（202）后的提示 */
export const PROBE_REFRESH_TRIGGERED_MESSAGE = '已触发探活，正在等待结果…'

/** 探活结果已刷新 */
export const PROBE_REFRESH_DONE_MESSAGE = '探活结果已更新'

/** 轮询超时仍未见 lastProbeAt 变化 */
export const PROBE_REFRESH_TIMEOUT_MESSAGE = '探活仍在进行，请稍后手动刷新列表'

/**
 * 手动探活后轮询间隔。
 * 后端单次读超时约 10s，不宜过密。
 */
export const PROBE_REFRESH_POLL_INTERVAL_MS = 1500

/**
 * 手动探活轮询上限。
 * 对齐后端量级：MCP 握手 + tools/list 多次串行请求（约 3×读超时）再加余量。
 * 对应 ProbeTimeouts.PROBE_READ_TIMEOUT / SSE 截止。
 */
export const PROBE_REFRESH_POLL_MAX_MS = 60_000

/** 探活状态 → 中文标签 */
export const PROBE_STATUS_LABEL: Record<string, string> = {
  [PROBE_STATUS_UNPROBED]: '未探测',
  [PROBE_STATUS_OK]: '正常',
  [PROBE_STATUS_AUTH_FAILED]: '鉴权失败',
  [PROBE_STATUS_UNREACHABLE]: '不可达',
  [PROBE_STATUS_BAD_RESPONSE]: '响应异常',
  [PROBE_STATUS_UNVERIFIED]: '中枢未能验证',
}

/** Naive UI NTag type */
export type ProbeTagType = 'default' | 'error' | 'info' | 'success' | 'warning'

/** 探活状态 → Tag 配色（UNVERIFIED 用 warning，与宕机 error 区分） */
export const PROBE_STATUS_TAG_TYPE: Record<string, ProbeTagType> = {
  [PROBE_STATUS_UNPROBED]: 'default',
  [PROBE_STATUS_OK]: 'success',
  [PROBE_STATUS_AUTH_FAILED]: 'error',
  [PROBE_STATUS_UNREACHABLE]: 'error',
  [PROBE_STATUS_BAD_RESPONSE]: 'warning',
  [PROBE_STATUS_UNVERIFIED]: 'warning',
}

/** Overview：无连接 */
export const OVERVIEW_CONNECTION_UNCONFIGURED_LABEL = '未配置'

/** Overview：有连接但均未启用 */
export const OVERVIEW_CONNECTION_DISABLED_LABEL = '未启用'

/** Overview：已启用且探活正常 */
export const OVERVIEW_CONNECTION_OK_LABEL = '已接入'

/** Overview：已启用但出现宕机类探活失败 */
export const OVERVIEW_CONNECTION_OUTAGE_LABEL = '探活异常'

/** Overview：MCP 方言/握手未能验证（与宕机文案区分） */
export const OVERVIEW_CONNECTION_UNVERIFIED_LABEL = '未能验证'

/** Overview：已启用但尚未探测 */
export const OVERVIEW_CONNECTION_UNPROBED_LABEL = '未探测'

/** 宕机类探活状态（非 UNVERIFIED） */
export const PROBE_OUTAGE_STATUSES: ReadonlySet<string> = new Set([
  PROBE_STATUS_AUTH_FAILED,
  PROBE_STATUS_UNREACHABLE,
  PROBE_STATUS_BAD_RESPONSE,
])

/** 探活时间展示回退 */
export const PROBE_TIME_EMPTY_LABEL = '—'
