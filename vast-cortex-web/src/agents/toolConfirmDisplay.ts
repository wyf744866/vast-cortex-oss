/** HITL 确认面板：参数摘要 / 展开 JSON（对齐 Yuxi toolApproval） */

export function formatToolConfirmArgs(input: Record<string, unknown> | null | undefined): string {
  try {
    return JSON.stringify(input ?? {}, null, 2)
  } catch {
    return String(input ?? '')
  }
}

/** 一行摘要：优先挑关键字段，否则压成单行 JSON */
export function getToolConfirmSummary(
  name: string,
  input: Record<string, unknown> | null | undefined,
): string {
  const args = input ?? {}
  if (name === 'execute' || name === 'execute_sql') {
    const cmd = args.command ?? args.cmd ?? args.query ?? args.sql
    if (cmd != null && String(cmd).trim() !== '') {
      return String(cmd)
    }
  }
  if (name === 'write_file' || name === 'edit_file' || name === 'read_file') {
    const path = args.file_path ?? args.path ?? args.filePath
    if (path != null && String(path).trim() !== '') {
      return String(path)
    }
  }
  return formatToolConfirmArgs(args).replace(/\s+/g, ' ').trim()
}

export function getToolConfirmQuestion(name: string): string {
  if (name === 'execute') {
    return '是否允许执行以下命令？'
  }
  if (name === 'execute_sql') {
    return '是否允许执行以下 SQL？'
  }
  if (name === 'write_file') {
    return '是否允许写入此文件？'
  }
  if (name === 'edit_file') {
    return '是否允许编辑此文件？'
  }
  return '是否允许执行此工具操作？'
}
