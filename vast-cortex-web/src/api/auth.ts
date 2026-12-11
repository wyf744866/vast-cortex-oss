import axios from 'axios'
import http, { toApiError } from '@/api/http'
import { HTTP_DEFAULT_TIMEOUT_MS } from '@/constants'

export type UserRole = 'user' | 'admin' | 'superadmin'

export interface LoginResult {
  accessToken: string
  tokenType: string
  expiresInSeconds: number
  passwordChangeRecommended: boolean
}

export interface AdminMe {
  id: string
  username: string
  displayName: string
  role: UserRole
  passwordChangeRecommended: boolean
}

export interface ChangePasswordResult {
  reloginRequired: boolean
}

/**
 * 登录走 /api/v1/auth，与 admin 前缀 axios 实例分离；错误经 {@link toApiError} 与拦截器同契约。
 */
export async function login(username: string, password: string): Promise<LoginResult> {
  try {
    const response = await axios.post<LoginResult>(
      '/api/v1/auth/login',
      { username, password },
      { timeout: HTTP_DEFAULT_TIMEOUT_MS },
    )
    return response.data
  } catch (err) {
    throw toApiError(err)
  }
}

export async function fetchMe(): Promise<AdminMe> {
  const { data } = await http.get<AdminMe>('/me')
  return data
}

export async function changePassword(
  oldPassword: string,
  newPassword: string,
): Promise<ChangePasswordResult> {
  const { data } = await http.post<ChangePasswordResult>('/me/password', {
    oldPassword,
    newPassword,
  })
  return data
}
