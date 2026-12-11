export const PROVIDER_API_KEY_MASK = '****'
export const MODEL_API_KEY_MASK = '********'
export const MODEL_API_KEY_HINT = '不填则用供应商的密钥'
export const MODEL_API_KEY_KEEP_PLACEHOLDER = '已配置，留空则保留'
export const PROVIDER_API_KEY_KEEP_PLACEHOLDER = '留空则保留原密钥'
export const PROVIDER_API_KEY_OPTIONAL_PLACEHOLDER = '可选'

export function isMaskedApiKey(value: string | undefined | null): boolean {
  if (value == null) {
    return false
  }
  const trimmed = value.trim()
  return trimmed === PROVIDER_API_KEY_MASK || trimmed === MODEL_API_KEY_MASK
}

export function hasConfiguredSecret(value: string | undefined | null): boolean {
  if (value == null) {
    return false
  }
  return value.trim() !== ''
}

export function apiKeyForWrite(value: string | undefined | null): string | undefined {
  if (value == null) {
    return undefined
  }
  const trimmed = value.trim()
  if (trimmed === '' || isMaskedApiKey(trimmed)) {
    return undefined
  }
  return trimmed
}
