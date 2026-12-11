import type { AgentToolStep } from '@/agents/sessionStore'

const TOOL_STEP_SUMMARY_MAX_CHARS = 120
const TOOL_STEP_BODY_MAX_CHARS = 1200
const TOOL_STEP_FIELD_VALUE_MAX_CHARS = 240
/** execute_sql 详细结果最多展示行数 */
const EXECUTE_SQL_BODY_MAX_ROWS = 20

const TOOL_NAME_LABELS: Record<string, string> = {
  load_skill_through_path: '加载 Skill',
  read_file: '读取文件',
  grep_files: '搜索文件',
  glob_files: '匹配文件',
  execute_sql: '执行 SQL',
}

/** 仅匹配工具输出顶层的 Name/Description/Source/Content 行，勿用 i 以免误匹配 SKILL frontmatter 里的 name:/description: */
const STRUCTURED_FIELD_PATTERN =
  /(?:^|\n)(Name|Description|Source|Content(?:\s*\([^)]*\))?):\s*/g

export interface ToolStepField {
  label: string
  value: string
}

export interface ToolStepView {
  displayName: string
  summary: string
  fields: ToolStepField[]
  body: string
}

function truncate(text: string, maxChars: number): string {
  if (text.length <= maxChars) {
    return text
  }
  return `${text.slice(0, maxChars)}…`
}

function normalizeFieldLabel(raw: string): string {
  if (raw.startsWith('Name')) {
    return '名称'
  }
  if (raw.startsWith('Description')) {
    return '描述'
  }
  if (raw.startsWith('Source')) {
    return '来源'
  }
  if (raw.startsWith('Content')) {
    return '内容'
  }
  return raw
}

function formatToolDisplayName(name: string): string {
  const mapped = TOOL_NAME_LABELS[name]
  if (mapped != null) {
    return mapped
  }
  if (name.startsWith('search_')) {
    return `检索 · ${name.slice('search_'.length)}`
  }
  return name.replace(/_/g, ' ')
}

function extractStructuredFields(text: string): ToolStepField[] {
  const fields: ToolStepField[] = []
  const markers: Array<{ labelRaw: string; matchIndex: number; valueStart: number }> = []
  let match: RegExpExecArray | null = STRUCTURED_FIELD_PATTERN.exec(text)
  while (match != null) {
    markers.push({
      labelRaw: match[1],
      matchIndex: match.index,
      valueStart: match.index + match[0].length,
    })
    match = STRUCTURED_FIELD_PATTERN.exec(text)
  }
  STRUCTURED_FIELD_PATTERN.lastIndex = 0

  for (let i = 0; i < markers.length; i++) {
    const current = markers[i]
    let valueEnd = text.length
    if (i + 1 < markers.length) {
      valueEnd = markers[i + 1].matchIndex
    }
    let value = text.slice(current.valueStart, valueEnd).trim()
    let label = normalizeFieldLabel(current.labelRaw)
    if (label === '内容') {
      value = truncate(value, TOOL_STEP_BODY_MAX_CHARS)
    } else {
      value = truncate(value, TOOL_STEP_FIELD_VALUE_MAX_CHARS)
    }
    if (value === '') {
      continue
    }
    fields.push({ label, value })
  }
  return fields
}

function stripMarkdownCodeFence(text: string): string {
  let trimmed = text.trim()
  if (trimmed === '') {
    return ''
  }
  const openMatch = trimmed.match(/^`{3,}markdown[^\n]*\n/i)
  if (openMatch != null) {
    trimmed = trimmed.slice(openMatch[0].length)
  }
  const closeMatch = trimmed.match(/\n`{3,}\s*$/)
  if (closeMatch != null && closeMatch.index != null) {
    trimmed = trimmed.slice(0, closeMatch.index).trim()
  }
  return trimmed
}

function readYamlScalar(yaml: string, key: string): string {
  const pattern = new RegExp(`^${key}\\s*:\\s*(.+)$`, 'im')
  const match = yaml.match(pattern)
  if (match == null) {
    return ''
  }
  return match[1].trim().replace(/^['"]|['"]$/g, '')
}

function readYamlList(yaml: string, key: string): string[] {
  const lines = yaml.split('\n')
  const items: string[] = []
  let inList = false
  for (const line of lines) {
    const trimmed = line.trim()
    if (new RegExp(`^${key}\\s*:`, 'i').test(trimmed)) {
      inList = true
      const rest = trimmed.replace(new RegExp(`^${key}\\s*:\\s*`, 'i'), '').trim()
      if (rest.startsWith('[')) {
        const end = rest.indexOf(']')
        if (end > 0) {
          const inner = rest.slice(1, end)
          for (const part of inner.split(',')) {
            const value = part.trim().replace(/^['"]|['"]$/g, '')
            if (value !== '') {
              items.push(value)
            }
          }
        }
        inList = false
      }
      continue
    }
    if (!inList) {
      continue
    }
    const itemMatch = trimmed.match(/^-\s+(.+)$/)
    if (itemMatch != null) {
      items.push(itemMatch[1].trim().replace(/^['"]|['"]$/g, ''))
      continue
    }
    if (trimmed !== '') {
      inList = false
    }
  }
  return items
}

function splitSkillFileContent(raw: string): { frontmatter: string; markdown: string } {
  const text = raw.trim()
  if (text === '') {
    return { frontmatter: '', markdown: '' }
  }
  const fenced = text.match(/^---\r?\n([\s\S]*?)\r?\n---\r?\n?([\s\S]*)$/)
  if (fenced != null) {
    return { frontmatter: fenced[1], markdown: fenced[2].trim() }
  }
  const headingIndex = text.search(/^#\s+/m)
  if (headingIndex > 0) {
    return {
      frontmatter: text.slice(0, headingIndex).trim(),
      markdown: text.slice(headingIndex).trim(),
    }
  }
  if (text.includes('schemaVersion:') || text.includes('knowledgeCorpora:')) {
    return { frontmatter: text, markdown: '' }
  }
  return { frontmatter: '', markdown: text }
}

function parseLoadSkillOutput(detail: string): Pick<ToolStepView, 'summary' | 'fields' | 'body'> {
  const loadedMatch = detail.match(/Successfully loaded skill:\s*(\S+)/i)
  const structured = extractStructuredFields(detail)

  let name = ''
  let description = ''
  let source = ''
  let contentRaw = ''
  for (const field of structured) {
    if (field.label === '名称') {
      name = field.value
    } else if (field.label === '描述') {
      description = field.value
    } else if (field.label === '来源') {
      source = field.value
    } else if (field.label === '内容') {
      contentRaw = field.value
    }
  }
  if (name === '' && loadedMatch != null) {
    name = loadedMatch[1].replace(/_.*$/, '')
  }

  contentRaw = stripMarkdownCodeFence(contentRaw)
  const { frontmatter } = splitSkillFileContent(contentRaw)
  if (name === '') {
    name = readYamlScalar(frontmatter, 'name')
  }
  if (description === '') {
    description = readYamlScalar(frontmatter, 'description')
  }

  const corpora = readYamlList(frontmatter, 'knowledgeCorpora')
  const maxCapability = readYamlScalar(frontmatter, 'maxCapability')

  let summary = '已加载 Skill'
  if (name !== '') {
    summary = `已加载 Skill · ${name}`
  }

  const fields: ToolStepField[] = []
  if (name !== '') {
    fields.push({ label: '名称', value: name })
  }
  if (description !== '') {
    fields.push({ label: '描述', value: description })
  }
  if (source !== '') {
    fields.push({ label: '来源', value: source })
  }
  if (corpora.length > 0) {
    fields.push({ label: '语料库', value: corpora.join(', ') })
  }
  if (maxCapability !== '') {
    fields.push({ label: '能力级别', value: maxCapability })
  }

  return { summary, fields, body: '' }
}

function parseSearchOutput(detail: string): Pick<ToolStepView, 'summary' | 'fields' | 'body'> {
  const hitMatch = detail.match(/^\[(.+?)\]\s*命中\s*(\d+)\s*条:\n([\s\S]*)$/)
  if (hitMatch != null) {
    const query = hitMatch[1]
    const count = hitMatch[2]
    const body = truncate(hitMatch[3].trim(), TOOL_STEP_BODY_MAX_CHARS)
    return {
      summary: `查询「${query}」· 命中 ${count} 条`,
      fields: [],
      body,
    }
  }
  const missMatch = detail.match(/^\[(.+?)\]\s*(.+)$/)
  if (missMatch != null && missMatch[2].includes('未命中')) {
    return {
      summary: `查询「${missMatch[1]}」· 未命中`,
      fields: [],
      body: '',
    }
  }
  const requiredMatch = detail.match(/^\[(.+?)\]\s*query is required$/i)
  if (requiredMatch != null) {
    return {
      summary: '缺少检索关键词',
      fields: [],
      body: detail,
    }
  }
  return {
    summary: truncate(detail.split('\n')[0], TOOL_STEP_SUMMARY_MAX_CHARS),
    fields: [],
    body: truncate(detail, TOOL_STEP_BODY_MAX_CHARS),
  }
}

function parseGenericOutput(detail: string): Pick<ToolStepView, 'summary' | 'fields' | 'body'> {
  const fields = extractStructuredFields(detail)
  if (fields.length > 0) {
    const firstLine = detail.split('\n')[0]
    return {
      summary: truncate(firstLine, TOOL_STEP_SUMMARY_MAX_CHARS),
      fields,
      body: '',
    }
  }
  const lines = detail.split('\n')
  if (lines.length === 1) {
    return {
      summary: truncate(detail, TOOL_STEP_SUMMARY_MAX_CHARS),
      fields: [],
      body: '',
    }
  }
  return {
    summary: truncate(lines[0], TOOL_STEP_SUMMARY_MAX_CHARS),
    fields: [],
    body: truncate(lines.slice(1).join('\n').trim(), TOOL_STEP_BODY_MAX_CHARS),
  }
}

/** execute_sql 返回：{ columns, rows, row_count, ... } */
function parseExecuteSqlOutput(detail: string): Pick<ToolStepView, 'summary' | 'fields' | 'body'> | null {
  const trimmed = detail.trim()
  if (!trimmed.startsWith('{')) {
    return null
  }
  let parsed: unknown
  try {
    parsed = JSON.parse(trimmed)
  } catch {
    return null
  }
  if (parsed == null || typeof parsed !== 'object' || Array.isArray(parsed)) {
    return null
  }
  const obj = parsed as Record<string, unknown>
  const columnsRaw = obj.columns
  const rowsRaw = obj.rows
  if (!Array.isArray(columnsRaw) || !Array.isArray(rowsRaw)) {
    return null
  }
  const columns: string[] = []
  for (const col of columnsRaw) {
    columns.push(String(col))
  }
  let rowCount = rowsRaw.length
  if (typeof obj.row_count === 'number' && Number.isFinite(obj.row_count)) {
    rowCount = obj.row_count
  }

  let summary = `返回 ${rowCount} 行`
  if (rowCount === 1 && rowsRaw[0] != null && typeof rowsRaw[0] === 'object' && !Array.isArray(rowsRaw[0])) {
    const row = rowsRaw[0] as Record<string, unknown>
    const parts: string[] = []
    for (const col of columns) {
      if (Object.prototype.hasOwnProperty.call(row, col)) {
        parts.push(`${col}=${String(row[col])}`)
      }
    }
    if (parts.length > 0) {
      summary = truncate(parts.join(' · '), TOOL_STEP_SUMMARY_MAX_CHARS)
    }
  } else if (rowCount === 0) {
    summary = '返回 0 行'
  }

  const fields: ToolStepField[] = []
  if (columns.length > 0) {
    fields.push({
      label: '列',
      value: truncate(columns.join(', '), TOOL_STEP_FIELD_VALUE_MAX_CHARS),
    })
  }
  fields.push({ label: '行数', value: String(rowCount) })

  const bodyLines: string[] = []
  if (columns.length > 0) {
    bodyLines.push(columns.join('\t'))
  }
  const limit = Math.min(rowsRaw.length, EXECUTE_SQL_BODY_MAX_ROWS)
  for (let i = 0; i < limit; i++) {
    const item = rowsRaw[i]
    if (item != null && typeof item === 'object' && !Array.isArray(item)) {
      const row = item as Record<string, unknown>
      const cells: string[] = []
      for (const col of columns) {
        const v = row[col]
        cells.push(v == null ? '' : String(v))
      }
      bodyLines.push(cells.join('\t'))
    } else {
      bodyLines.push(String(item))
    }
  }
  if (rowsRaw.length > EXECUTE_SQL_BODY_MAX_ROWS) {
    bodyLines.push(`… 另有 ${rowsRaw.length - EXECUTE_SQL_BODY_MAX_ROWS} 行未展示`)
  }

  return {
    summary,
    fields,
    body: truncate(bodyLines.join('\n'), TOOL_STEP_BODY_MAX_CHARS),
  }
}

function looksLikeExecuteSqlJson(detail: string): boolean {
  const trimmed = detail.trim()
  return trimmed.includes('"columns"') && trimmed.includes('"rows"')
}

export function buildToolStepView(step: AgentToolStep): ToolStepView {
  const displayName = formatToolDisplayName(step.name)
  if (!step.completed) {
    return {
      displayName,
      summary: '',
      fields: [],
      body: step.detail !== '' ? truncate(step.detail, TOOL_STEP_BODY_MAX_CHARS) : '',
    }
  }
  // 无 detail 的「已完成」多为 HITL 收口空壳；状态点已表达完成，不再重复 summary
  if (step.detail === '') {
    return {
      displayName,
      summary: '',
      fields: [],
      body: '',
    }
  }

  let parsed: Pick<ToolStepView, 'summary' | 'fields' | 'body'>
  if (step.name === 'load_skill_through_path' || step.detail.includes('Successfully loaded skill:')) {
    parsed = parseLoadSkillOutput(step.detail)
  } else if (
    step.name === 'execute_sql'
    || looksLikeExecuteSqlJson(step.detail)
  ) {
    const sqlParsed = parseExecuteSqlOutput(step.detail)
    parsed = sqlParsed != null ? sqlParsed : parseGenericOutput(step.detail)
  } else if (step.name.startsWith('search_') || step.detail.startsWith('[')) {
    parsed = parseSearchOutput(step.detail)
  } else {
    parsed = parseGenericOutput(step.detail)
  }

  return {
    displayName,
    summary: parsed.summary,
    fields: parsed.fields,
    body: parsed.body,
  }
}
