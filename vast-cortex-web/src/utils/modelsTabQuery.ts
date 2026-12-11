export type ModelsTabKey = 'system' | 'providers'

export function parseModelsTab(raw: unknown): ModelsTabKey {
  if (raw === 'system') {
    return 'system'
  }
  return 'providers'
}

export function parseExpandProviderId(raw: unknown): string | null {
  if (typeof raw !== 'string') {
    return null
  }
  const id = raw.trim()
  if (id === '') {
    return null
  }
  return id
}
