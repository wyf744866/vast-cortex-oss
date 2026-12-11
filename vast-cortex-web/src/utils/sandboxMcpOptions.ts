import type { RemoteMcpItem } from '@/api/remoteMcp'

/** 探活摘要是否声明 execute_sql 工具。 */
export function hasExecuteSql(item: RemoteMcpItem): boolean {
  const summary = item.probeSummary ?? ''
  return summary.toLowerCase().includes('execute_sql')
}

/**
 * 沙箱 MCP 下拉选项：含 execute_sql 置顶；标签含 transport，http 标「推荐」。
 */
export function buildSandboxMcpOptions(
  items: RemoteMcpItem[],
): { label: string; value: string }[] {
  const sorted = [...items].sort((a, b) => {
    const ae = hasExecuteSql(a) ? 0 : 1
    const be = hasExecuteSql(b) ? 0 : 1
    if (ae !== be) {
      return ae - be
    }
    return (a.name || a.id).localeCompare(b.name || b.id)
  })
  return sorted.map((item) => {
    const tags: string[] = []
    if (hasExecuteSql(item)) {
      tags.push('execute_sql')
    }
    tags.push(item.transport || 'http')
    if (item.transport === 'http') {
      tags.push('推荐')
    }
    return {
      value: item.id,
      label: `${item.name || item.id} [${tags.join(' · ')}]`,
    }
  })
}
