/** Agents 固定场景（开源版不提供场景对话，保留类型与查询辅助给历史会话兼容） */
export interface AgentScenario {
  id: string
  label: string
  placeholder: string
  hint: string
  enabled: boolean
}

export const DEFAULT_SCENARIO_ID = ''

export const CLOSED_SCENARIO_TOOLTIP = '该场景将在后续版本开放'

export const AGENT_SCENARIOS: AgentScenario[] = []

const SCENARIO_BY_ID: Record<string, AgentScenario> = {}

export function getAgentScenario(id: string | undefined | null): AgentScenario | null {
  if (id == null || id === '') {
    return null
  }
  const s = SCENARIO_BY_ID[id]
  if (s == null) {
    return null
  }
  return s
}

export function isScenarioEnabled(id: string): boolean {
  const s = SCENARIO_BY_ID[id]
  if (s == null) {
    return false
  }
  return s.enabled
}
