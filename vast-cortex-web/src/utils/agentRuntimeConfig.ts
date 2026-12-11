import type {
  AgentCompactionConfig,
  AgentRuntimeConfig,
  AgentToolResultEvictionConfig,
} from '@/api/agentDefinitions'

/**
 * 与后端 {@code AgentDefinitionConstants} 对齐的 runtime 默认值与边界。
 * 改后端常量时必须同步本文件；仓库暂无前端单测，靠注释与后端
 * {@code AgentRuntimeConstantsParityTest} 双侧锚定。
 */

/** 对齐后端 RUNTIME_MAX_ITERS_DEFAULT */
export const RUNTIME_MAX_ITERS_DEFAULT = 10
/** 对齐后端 RUNTIME_MAX_ITERS_MIN */
export const RUNTIME_MAX_ITERS_MIN = 1
/** 对齐后端 RUNTIME_MAX_ITERS_MAX */
export const RUNTIME_MAX_ITERS_MAX = 500

/** 对齐后端 RUNTIME_MODEL_RETRY_COUNT_DEFAULT */
export const RUNTIME_MODEL_RETRY_COUNT_DEFAULT = 2
/** 对齐后端 RUNTIME_MODEL_RETRY_COUNT_MIN */
export const RUNTIME_MODEL_RETRY_COUNT_MIN = 0
/** 对齐后端 RUNTIME_MODEL_RETRY_COUNT_MAX */
export const RUNTIME_MODEL_RETRY_COUNT_MAX = 9

/** 对齐后端 RUNTIME_COMPACTION_ENABLED_DEFAULT */
export const RUNTIME_COMPACTION_ENABLED_DEFAULT = true
/** 对齐后端 RUNTIME_COMPACTION_TRIGGER_TOKENS_DEFAULT（0=动态跟随模型窗口） */
export const RUNTIME_COMPACTION_TRIGGER_TOKENS_DEFAULT = 0
/** 对齐后端 RUNTIME_COMPACTION_TRIGGER_TOKENS_MIN */
export const RUNTIME_COMPACTION_TRIGGER_TOKENS_MIN = 0
/** 对齐后端 RUNTIME_COMPACTION_TRIGGER_TOKENS_STATIC_MIN（非 0 时的静态下限） */
export const RUNTIME_COMPACTION_TRIGGER_TOKENS_STATIC_MIN = 1_000
/** 对齐后端 RUNTIME_COMPACTION_TRIGGER_TOKENS_MAX */
export const RUNTIME_COMPACTION_TRIGGER_TOKENS_MAX = 2_000_000
/** 对齐后端 RUNTIME_COMPACTION_TRIGGER_MESSAGES_DEFAULT */
export const RUNTIME_COMPACTION_TRIGGER_MESSAGES_DEFAULT = 50
/** 对齐后端 RUNTIME_COMPACTION_TRIGGER_MESSAGES_MIN */
export const RUNTIME_COMPACTION_TRIGGER_MESSAGES_MIN = 0
/** 对齐后端 RUNTIME_COMPACTION_TRIGGER_MESSAGES_MAX */
export const RUNTIME_COMPACTION_TRIGGER_MESSAGES_MAX = 2_000
/** 对齐后端 RUNTIME_COMPACTION_KEEP_MESSAGES_DEFAULT */
export const RUNTIME_COMPACTION_KEEP_MESSAGES_DEFAULT = 20
/** 对齐后端 RUNTIME_COMPACTION_KEEP_MESSAGES_MIN */
export const RUNTIME_COMPACTION_KEEP_MESSAGES_MIN = 1
/** 对齐后端 RUNTIME_COMPACTION_KEEP_MESSAGES_MAX */
export const RUNTIME_COMPACTION_KEEP_MESSAGES_MAX = 200

/** 对齐后端 RUNTIME_TOOL_RESULT_EVICTION_ENABLED_DEFAULT */
export const RUNTIME_TOOL_RESULT_EVICTION_ENABLED_DEFAULT = true
/** 对齐后端 RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_DEFAULT */
export const RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_DEFAULT = 80_000
/** 对齐后端 RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_MIN */
export const RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_MIN = 5_000
/** 对齐后端 RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_MAX */
export const RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_MAX = 1_000_000

export interface AgentRuntimeFormState {
  maxIters: number
  modelRetryCount: number
  compactionEnabled: boolean
  triggerTokens: number
  triggerMessages: number
  keepMessages: number
  toolResultEvictionEnabled: boolean
  maxResultChars: number
}

type NumberFieldKey =
  | 'maxIters'
  | 'modelRetryCount'
  | 'triggerTokens'
  | 'triggerMessages'
  | 'keepMessages'
  | 'maxResultChars'

type BoolFieldKey = 'compactionEnabled' | 'toolResultEvictionEnabled'

interface NumberFieldSpec {
  key: NumberFieldKey
  min: number
  max: number
  defaultValue: number
  read: (raw: AgentRuntimeConfig) => number | null | undefined
  clamp?: (value: number | null | undefined, defaultValue: number) => number
}

interface BoolFieldSpec {
  key: BoolFieldKey
  defaultValue: boolean
  read: (raw: AgentRuntimeConfig) => boolean | null | undefined
}

function clamp(value: number, min: number, max: number, fallback: number): number {
  if (!Number.isFinite(value)) {
    return fallback
  }
  if (value < min) {
    return min
  }
  if (value > max) {
    return max
  }
  return Math.trunc(value)
}

function clampBounded(
  value: number | null | undefined,
  min: number,
  max: number,
  defaultValue: number,
): number {
  return clamp(value ?? defaultValue, min, max, defaultValue)
}

/** 0=动态；非 0 须 >= STATIC_MIN；`1..999` 回落默认。 */
function clampTriggerTokens(
  value: number | null | undefined,
  defaultValue: number,
): number {
  if (value == null || !Number.isFinite(value)) {
    return defaultValue
  }
  const resolved = Math.trunc(value)
  if (resolved === 0) {
    return 0
  }
  if (
    resolved < RUNTIME_COMPACTION_TRIGGER_TOKENS_STATIC_MIN ||
    resolved > RUNTIME_COMPACTION_TRIGGER_TOKENS_MAX
  ) {
    return defaultValue
  }
  return resolved
}

/** 单一字段表：default / 读回显 / 写提交共用，新增配置项只加一行。 */
const NUMBER_FIELDS: readonly NumberFieldSpec[] = [
  {
    key: 'maxIters',
    min: RUNTIME_MAX_ITERS_MIN,
    max: RUNTIME_MAX_ITERS_MAX,
    defaultValue: RUNTIME_MAX_ITERS_DEFAULT,
    read: (raw) => raw.maxIters,
  },
  {
    key: 'modelRetryCount',
    min: RUNTIME_MODEL_RETRY_COUNT_MIN,
    max: RUNTIME_MODEL_RETRY_COUNT_MAX,
    defaultValue: RUNTIME_MODEL_RETRY_COUNT_DEFAULT,
    read: (raw) => raw.modelRetryCount,
  },
  {
    key: 'triggerTokens',
    min: RUNTIME_COMPACTION_TRIGGER_TOKENS_MIN,
    max: RUNTIME_COMPACTION_TRIGGER_TOKENS_MAX,
    defaultValue: RUNTIME_COMPACTION_TRIGGER_TOKENS_DEFAULT,
    read: (raw) => raw.compaction?.triggerTokens,
    clamp: clampTriggerTokens,
  },
  {
    key: 'triggerMessages',
    min: RUNTIME_COMPACTION_TRIGGER_MESSAGES_MIN,
    max: RUNTIME_COMPACTION_TRIGGER_MESSAGES_MAX,
    defaultValue: RUNTIME_COMPACTION_TRIGGER_MESSAGES_DEFAULT,
    read: (raw) => raw.compaction?.triggerMessages,
  },
  {
    key: 'keepMessages',
    min: RUNTIME_COMPACTION_KEEP_MESSAGES_MIN,
    max: RUNTIME_COMPACTION_KEEP_MESSAGES_MAX,
    defaultValue: RUNTIME_COMPACTION_KEEP_MESSAGES_DEFAULT,
    read: (raw) => raw.compaction?.keepMessages,
  },
  {
    key: 'maxResultChars',
    min: RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_MIN,
    max: RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_MAX,
    defaultValue: RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_DEFAULT,
    read: (raw) => raw.toolResultEviction?.maxResultChars,
  },
]

const BOOL_FIELDS: readonly BoolFieldSpec[] = [
  {
    key: 'compactionEnabled',
    defaultValue: RUNTIME_COMPACTION_ENABLED_DEFAULT,
    read: (raw) => raw.compaction?.enabled,
  },
  {
    key: 'toolResultEvictionEnabled',
    defaultValue: RUNTIME_TOOL_RESULT_EVICTION_ENABLED_DEFAULT,
    read: (raw) => raw.toolResultEviction?.enabled,
  },
]

function emptyForm(): AgentRuntimeFormState {
  return {
    maxIters: 0,
    modelRetryCount: 0,
    compactionEnabled: false,
    triggerTokens: 0,
    triggerMessages: 0,
    keepMessages: 0,
    toolResultEvictionEnabled: false,
    maxResultChars: 0,
  }
}

export function defaultRuntimeForm(): AgentRuntimeFormState {
  const form = emptyForm()
  for (const field of NUMBER_FIELDS) {
    form[field.key] = field.defaultValue
  }
  for (const field of BOOL_FIELDS) {
    form[field.key] = field.defaultValue
  }
  return form
}

/** 读接口 / 快照回显：缺省字段补齐为现网默认。 */
export function normalizeRuntimeRead(
  raw: AgentRuntimeConfig | null | undefined,
): AgentRuntimeFormState {
  const form = defaultRuntimeForm()
  if (raw == null) {
    return form
  }
  for (const field of NUMBER_FIELDS) {
    form[field.key] = field.clamp
      ? field.clamp(field.read(raw), field.defaultValue)
      : clampBounded(field.read(raw), field.min, field.max, field.defaultValue)
  }
  for (const field of BOOL_FIELDS) {
    form[field.key] = field.read(raw) ?? field.defaultValue
  }
  return form
}

/** 组装写入体；始终带齐字段，避免后端对部分省略另做解释。 */
export function buildRuntimeWrite(state: AgentRuntimeFormState): AgentRuntimeConfig {
  const numbers = {} as Record<NumberFieldKey, number>
  for (const field of NUMBER_FIELDS) {
    numbers[field.key] = field.clamp
      ? field.clamp(state[field.key], field.defaultValue)
      : clampBounded(state[field.key], field.min, field.max, field.defaultValue)
  }
  const compaction: AgentCompactionConfig = {
    enabled: state.compactionEnabled,
    triggerTokens: numbers.triggerTokens,
    triggerMessages: numbers.triggerMessages,
    keepMessages: numbers.keepMessages,
  }
  const toolResultEviction: AgentToolResultEvictionConfig = {
    enabled: state.toolResultEvictionEnabled,
    maxResultChars: numbers.maxResultChars,
  }
  return {
    maxIters: numbers.maxIters,
    modelRetryCount: numbers.modelRetryCount,
    compaction,
    toolResultEviction,
  }
}
