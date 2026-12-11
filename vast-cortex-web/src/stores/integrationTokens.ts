import { defineStore } from 'pinia'

/**
 * 开源版不保留第三方产品 Token 本地占位；保留 store 供登出钩子调用。
 */
export const useIntegrationTokensStore = defineStore('integrationTokens', () => {
  function clearAll(): void {
    // no-op
  }

  return {
    clearAll,
  }
})
