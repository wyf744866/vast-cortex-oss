import axios, { type AxiosError, type InternalAxiosRequestConfig } from 'axios'
import {
  ADMIN_API_PREFIX,
  BUSINESS_API_PREFIX,
  DEFAULT_TENANT_ID,
  HTTP_DEFAULT_TIMEOUT_MS,
  TENANT_ID_HEADER,
  TOKEN_STORAGE_KEY,
} from '@/constants'

export class ApiError extends Error {
  readonly code: string
  readonly status: number

  constructor(code: string, status: number, message: string) {
    super(message)
    this.name = 'ApiError'
    this.code = code
    this.status = status
  }
}

/** 将 axios 失败统一为 ApiError（超时中文提示等与拦截器同一契约）。 */
export function toApiError(error: unknown): ApiError {
  if (error instanceof ApiError) {
    return error
  }
  const ax = error as AxiosError<{ error?: string; message?: string }>
  const status = ax.response?.status ?? 0
  const body = ax.response?.data
  let code = 'internal_error'
  let message = (typeof ax.message === 'string' && ax.message !== '') ? ax.message : 'request failed'
  const timedOut =
    ax.code === 'ECONNABORTED' ||
    (typeof ax.message === 'string' && ax.message.toLowerCase().includes('timeout'))
  if (timedOut && body == null) {
    code = 'request_timeout'
    message = '请求超时，请稍后重试或检查网关连通性'
  }
  if (body != null && typeof body === 'object') {
    if (typeof body.error === 'string' && body.error !== '') {
      code = body.error
    }
    if (typeof body.message === 'string' && body.message !== '') {
      message = body.message
    }
  }
  return new ApiError(code, status, message)
}

/** 展示用：优先后端 message，否则 fallback */
export function apiErrorMessage(error: unknown, fallback: string): string {
  const apiErr = toApiError(error)
  if (apiErr.message !== '') {
    return apiErr.message
  }
  return fallback
}

const http = axios.create({
  baseURL: ADMIN_API_PREFIX,
  timeout: HTTP_DEFAULT_TIMEOUT_MS,
})

/** 业务面（/api/v1）axios 实例：复用同一套鉴权与 401 处理。 */
export const businessHttp = axios.create({
  baseURL: BUSINESS_API_PREFIX,
  timeout: HTTP_DEFAULT_TIMEOUT_MS,
})

let handlingUnauthorized = false

function readToken(): string {
  const value = sessionStorage.getItem(TOKEN_STORAGE_KEY)
  if (value == null) {
    return ''
  }
  return value
}

function clearToken(): void {
  sessionStorage.removeItem(TOKEN_STORAGE_KEY)
}

function isOnLoginPage(): boolean {
  const path = window.location.pathname
  return path === '/console/login' || path.endsWith('/login')
}

function redirectToLoginOnce(): void {
  if (handlingUnauthorized) {
    return
  }
  handlingUnauthorized = true
  clearToken()
  const base = import.meta.env.BASE_URL || '/console/'
  const loginUrl = `${base.replace(/\/?$/, '/') }login`
  if (!isOnLoginPage()) {
    window.location.assign(loginUrl)
  }
  window.setTimeout(() => {
    handlingUnauthorized = false
  }, 1500)
}

function attachAuthInterceptors(client: typeof http): void {
  client.interceptors.request.use((config: InternalAxiosRequestConfig) => {
    const token = readToken()
    if (token !== '') {
      config.headers.set('Authorization', `Bearer ${token}`)
    }
    config.headers.set(TENANT_ID_HEADER, DEFAULT_TENANT_ID)
    return config
  })

  client.interceptors.response.use(
    (response) => response,
    (error: AxiosError<{ error?: string; message?: string }>) => {
      const apiError = toApiError(error)
      if (apiError.status === 401 || apiError.code === 'admin_unauthorized') {
        if (!isOnLoginPage()) {
          redirectToLoginOnce()
        }
      }
      return Promise.reject(apiError)
    },
  )
}

attachAuthInterceptors(http)
attachAuthInterceptors(businessHttp)

export default http
