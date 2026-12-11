/** 与后端 BuiltinToolCatalog 对齐；不含 execute（由 shell 能力位表达）。 */

export const BUILTIN_WRITE_TOOLS = ['write_file', 'edit_file', 'memory_save'] as const

export const BUILTIN_READ_ONLY_DEFAULTS = [
  'read_file',
  'grep_files',
  'glob_files',
  'list_files',
  'memory_search',
  'memory_get',
  'session_search',
  'session_list',
  'session_history',
  'web_fetch',
  'web_search',
] as const

export const BUILTIN_SUBAGENT_TOOLS = [
  'agent_spawn',
  'agent_send',
  'agent_list',
  'task_output',
  'task_list',
  'task_cancel',
] as const

export type BuiltinToolName =
  | (typeof BUILTIN_WRITE_TOOLS)[number]
  | (typeof BUILTIN_READ_ONLY_DEFAULTS)[number]
  | (typeof BUILTIN_SUBAGENT_TOOLS)[number]

export type BuiltinToolGroup = 'read' | 'write' | 'subagent'

export interface BuiltinToolOption {
  name: BuiltinToolName
  group: BuiltinToolGroup
  /** 卡片主标题，当前与工具名一致 */
  label: string
  /** 一行能力说明 */
  description: string
  /** 分组标签文案 */
  tag: string
  risk?: boolean
}

const GROUP_TAG: Record<BuiltinToolGroup, string> = {
  read: '只读',
  write: '写盘',
  subagent: '子 Agent',
}

const READ_DESCRIPTIONS: Record<(typeof BUILTIN_READ_ONLY_DEFAULTS)[number], string> = {
  read_file: '读取工作区内文件内容',
  grep_files: '在文件中搜索匹配文本',
  glob_files: '按通配符查找文件路径',
  list_files: '列出目录下的文件',
  memory_search: '检索长期记忆片段',
  memory_get: '按 id 读取记忆条目',
  session_search: '搜索历史会话内容',
  session_list: '列出可用会话',
  session_history: '读取指定会话消息',
  web_fetch: '抓取指定 URL 页面',
  web_search: '联网关键词搜索',
}

const WRITE_DESCRIPTIONS: Record<(typeof BUILTIN_WRITE_TOOLS)[number], string> = {
  write_file: '创建或覆盖写入文件',
  edit_file: '按片段编辑已有文件',
  memory_save: '写入或更新长期记忆',
}

const SUBAGENT_DESCRIPTIONS: Record<(typeof BUILTIN_SUBAGENT_TOOLS)[number], string> = {
  agent_spawn: '拉起子 Agent 执行任务',
  agent_send: '向已拉起的子 Agent 发消息',
  agent_list: '列出当前活跃子 Agent',
  task_output: '读取异步任务输出',
  task_list: '列出异步任务',
  task_cancel: '取消进行中的任务',
}

function option(
  name: BuiltinToolName,
  group: BuiltinToolGroup,
  description: string,
  risk?: boolean,
): BuiltinToolOption {
  return {
    name,
    group,
    label: name,
    description,
    tag: GROUP_TAG[group],
    risk,
  }
}

export const BUILTIN_TOOL_OPTIONS: BuiltinToolOption[] = [
  ...BUILTIN_READ_ONLY_DEFAULTS.map((name) => option(name, 'read', READ_DESCRIPTIONS[name])),
  ...BUILTIN_WRITE_TOOLS.map((name) => option(name, 'write', WRITE_DESCRIPTIONS[name], true)),
  ...BUILTIN_SUBAGENT_TOOLS.map((name) => option(name, 'subagent', SUBAGENT_DESCRIPTIONS[name])),
]

export function defaultBuiltinSelection(): string[] {
  return [...BUILTIN_READ_ONLY_DEFAULTS]
}
