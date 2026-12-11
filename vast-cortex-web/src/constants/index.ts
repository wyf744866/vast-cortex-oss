/** Admin API 前缀（同源） */
export const ADMIN_API_PREFIX = '/api/v1/admin'

/** sessionStorage 中控制台 JWT 的键 */
export const TOKEN_STORAGE_KEY = 'vast-cortex-admin-jwt'

/** sessionStorage 中当前登录用户名的键 */
export const USERNAME_STORAGE_KEY = 'vast-cortex-username'

/** 业务面 API 前缀（API Key 鉴权） */
export const BUSINESS_API_PREFIX = '/api/v1'

/** T1 固定租户 */
export const DEFAULT_TENANT_ID = 'default'

/** 与 vast-cortex.agent.tenant-id-header 默认值对齐 */
export const TENANT_ID_HEADER = 'X-Tenant-Id'

/** 与 vast-cortex.agent.session-id-header 默认值对齐 */
export const SESSION_ID_HEADER = 'X-Session-Id'

/** 流式滚动跟随阈值：距底小于该值（px）时视为“贴底”并自动跟随 */
export const AGENT_SCROLL_FOLLOW_THRESHOLD_PX = 80

/** 单次 Agent 会话 message 最大长度（字符），对齐后端 AgentSessionConstants */
export const AGENT_SESSION_MESSAGE_MAX_CHARS = 32_768

/** 助手正文打字机：流式进行中每 tick 揭示字符数 */
export const AGENT_STREAM_REVEAL_CHARS_PER_TICK = 1

/** 流式进行中每 tick 间隔（毫秒），约 20 字/秒 */
export const AGENT_STREAM_REVEAL_INTERVAL_MS = 50

/** 待揭示 backlog 超过该阈值时进入快速排空 */
export const AGENT_STREAM_REVEAL_BACKLOG_THRESHOLD = 200

/** SSE 已 done、backlog 不大时略加速收尾 */
export const AGENT_STREAM_REVEAL_END_CHARS_PER_TICK = 2
export const AGENT_STREAM_REVEAL_END_INTERVAL_MS = 28

/** SSE 已 done 且 backlog 很大时快速排空（仍逐 tick，不一次性 flush） */
export const AGENT_STREAM_REVEAL_DRAIN_CHARS_PER_TICK = 6
export const AGENT_STREAM_REVEAL_DRAIN_INTERVAL_MS = 12

/** 思考区 SSE 分帧揭示：每帧追加字符数（约 250 字/秒，人眼可见的平滑增长） */
export const AGENT_THINKING_DISPLAY_CHARS_PER_FRAME = 4

/** 思考区分帧间隔（毫秒），约 60fps */
export const AGENT_THINKING_DISPLAY_FRAME_MS = 16

/** 思考区 pending 超过该阈值时加大每帧揭示量 */
export const AGENT_THINKING_DISPLAY_BACKLOG_THRESHOLD = 600

/** 思考区 backlog 大时每帧揭示字符数（约 1000 字/秒，长思考收尾不拖沓） */
export const AGENT_THINKING_DISPLAY_DRAIN_CHARS_PER_FRAME = 16

/** 流式中思考文字未积攒到该字符数时隐藏孤字（静默期以动画占位，避免「The 卡住」观感） */
export const AGENT_THINKING_DISPLAY_MIN_CHARS = 24

/** 知识库 BUILDING 状态轮询间隔（毫秒） */
export const RAG_STATUS_POLL_INTERVAL_MS = 3000

/** 重建受理后等待看到 BUILDING 的最长轮询时间（毫秒） */
export const RAG_STATUS_POLL_MAX_MS = 5 * 60 * 1000

/** 重建受理后若一直未进入 BUILDING，判定为未真正开建的最长等待（毫秒） */
export const RAG_REBUILD_BUILDING_WAIT_MS = 15_000

/** 轮询连续失败多少次后停止（瞬时错误不立刻停） */
export const RAG_STATUS_POLL_MAX_CONSECUTIVE_ERRORS = 5

/** 控制台 history base */
export const CONSOLE_BASE = '/console/'

/** axios 默认超时（毫秒） */
export const HTTP_DEFAULT_TIMEOUT_MS = 60_000

/** 与 AdminPasswordRules.MIN_UTF8_BYTES / AuthConstants.ADMIN_PASSWORD_MIN_LENGTH 对齐（UTF-8 字节，非 JS 字符串 length） */
export const ADMIN_PASSWORD_MIN_LENGTH = 6

/**
 * 与 AuthConstants.ADMIN_PASSWORD_MAX_LENGTH 对齐。
 * BCrypt 只使用前 72 个 UTF-8 字节，须用 TextEncoder 计字节，不能用 s.length。
 */
export const ADMIN_PASSWORD_MAX_LENGTH = 72

/** 改密表单新密码占位，面向最终用户（按「位」表述，不暴露字节/UTF-8）。 */
export const ADMIN_PASSWORD_NEW_PLACEHOLDER = `至少 ${ADMIN_PASSWORD_MIN_LENGTH} 位`

/** 新密码过短时的校验提示。 */
export const ADMIN_PASSWORD_TOO_SHORT_MESSAGE = `密码至少 ${ADMIN_PASSWORD_MIN_LENGTH} 位`

/** 新密码过长时的校验提示。 */
export const ADMIN_PASSWORD_TOO_LONG_MESSAGE = '密码过长'

/** 后端 password_length_invalid 映射：分不清过短/过长时用。 */
export const ADMIN_PASSWORD_LENGTH_INVALID_MESSAGE = '密码过短或过长'

const UTF8_ENCODER = new TextEncoder()

/** 管理员密码 UTF-8 字节数，与后端 AdminPasswordRules.utf8ByteLength 对齐。 */
export function adminPasswordUtf8ByteLength(password: string): number {
  return UTF8_ENCODER.encode(password).length
}

/** sessionStorage：本会话已关闭默认密码提示 */
export const PASSWORD_HINT_DISMISSED_KEY = 'vast-cortex-password-hint-dismissed'

/** 默认密码提示 toast 展示时长（毫秒） */
export const PASSWORD_HINT_TOAST_MS = 6000

/** 无历史能力时降级用：会话元数据（不含消息正文） */
export const AGENT_SESSIONS_STORAGE_KEY = 'vast-cortex-agent-sessions'

/**
 * 模型连通性测试超时（毫秒）。
 * 与后端 LLM 读超时默认 `VAST_CORTEX_LLM_READ_TIMEOUT=5m` 对齐，避免前端先超时。
 */
export const MODEL_TEST_TIMEOUT_MS = 5 * 60 * 1000

