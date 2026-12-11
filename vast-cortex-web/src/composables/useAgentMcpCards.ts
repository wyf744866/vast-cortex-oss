import type { RemoteMcpItem } from '@/api/remoteMcp'
import { computed, type ComputedRef, type Ref } from 'vue'

export interface AgentMcpCard {
  key: string
  name: string
  enabled: boolean
  missing: boolean
  /** 登记上的说明；缺失项没有 */
  description: string
}

/**
 * 定义表单 / 编辑页共用的 MCP 卡片选择逻辑（含停用、缺失项可取消勾选）。
 */
export function useAgentMcpCards(options: {
  formMcpNames: Ref<string[]>
  filteredMcps: Ref<RemoteMcpItem[]> | ComputedRef<RemoteMcpItem[]>
  mcpFilter: Ref<string>
  saving: Ref<boolean>
}): {
  mcpCards: ComputedRef<AgentMcpCard[]>
  isMcpSelected: (name: string) => boolean
  toggleMcp: (name: string) => void
  mcpCardDisabled: (card: AgentMcpCard) => boolean
  onMcpCard: (card: AgentMcpCard) => void
  mcpCardDesc: (card: AgentMcpCard) => string
} {
  function isMcpSelected(name: string): boolean {
    return options.formMcpNames.value.includes(name)
  }

  function toggleMcp(name: string): void {
    const next: string[] = []
    let found = false
    for (const n of options.formMcpNames.value) {
      if (n === name) {
        found = true
        continue
      }
      next.push(n)
    }
    if (!found) {
      next.push(name)
    }
    options.formMcpNames.value = next
  }

  const mcpCards = computed<AgentMcpCard[]>(() => {
    const cards: AgentMcpCard[] = []
    const known = new Set<string>()
    for (const m of options.filteredMcps.value) {
      if (m.name === '') {
        continue
      }
      let description = ''
      if (m.description != null) {
        description = m.description.trim()
      }
      cards.push({
        key: m.id,
        name: m.name,
        enabled: m.enabled,
        missing: false,
        description,
      })
      known.add(m.name)
    }
    const keyword = options.mcpFilter.value.trim().toLowerCase()
    for (const name of options.formMcpNames.value) {
      if (known.has(name)) {
        continue
      }
      if (keyword !== '' && !name.toLowerCase().includes(keyword)) {
        continue
      }
      cards.push({
        key: 'missing-' + name,
        name,
        enabled: false,
        missing: true,
        description: '',
      })
    }
    return cards
  })

  function mcpCardDisabled(card: AgentMcpCard): boolean {
    if (options.saving.value) {
      return true
    }
    if (card.enabled) {
      return false
    }
    return !isMcpSelected(card.name)
  }

  function onMcpCard(card: AgentMcpCard): void {
    if (mcpCardDisabled(card)) {
      return
    }
    toggleMcp(card.name)
  }

  function mcpCardDesc(card: AgentMcpCard): string {
    if (card.missing) {
      return '登记已删除，取消勾选后才能保存'
    }
    if (!card.enabled && isMcpSelected(card.name)) {
      return '已停用，取消勾选后才能保存'
    }
    if (!card.enabled) {
      return '已停用，不能写入定义'
    }
    if (card.description !== '') {
      return card.description
    }
    return '暂无描述'
  }

  return {
    mcpCards,
    isMcpSelected,
    toggleMcp,
    mcpCardDisabled,
    onMcpCard,
    mcpCardDesc,
  }
}
