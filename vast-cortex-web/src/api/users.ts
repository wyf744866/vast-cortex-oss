import http from '@/api/http'
import type { UserRole } from '@/api/auth'

export interface AdminUserItem {
  id: string
  username: string
  displayName: string
  role: UserRole | string
  status: string
  departmentId: string
  departmentName: string
  /** ISO-8601；从未登录则为 null */
  lastLoginAt: string | null
}

export interface AdminUserPage {
  items: AdminUserItem[]
  total: number
  page: number
  size: number
}

export async function listUsers(page = 1, size = 20): Promise<AdminUserPage> {
  const { data } = await http.get<AdminUserPage>('/users', { params: { page, size } })
  return data
}

export async function createUser(body: {
  username: string
  displayName?: string
  role?: string
  initialPassword: string
}): Promise<AdminUserItem> {
  const { data } = await http.post<AdminUserItem>('/users', body)
  return data
}

export async function updateUser(
  id: string,
  body: { displayName?: string; role?: string; status?: string },
): Promise<AdminUserItem> {
  const { data } = await http.put<AdminUserItem>(`/users/${encodeURIComponent(id)}`, body)
  return data
}

export async function deleteUser(id: string): Promise<void> {
  await http.delete(`/users/${encodeURIComponent(id)}`)
}

export async function resetUserPassword(id: string, newPassword: string): Promise<void> {
  await http.post(`/users/${encodeURIComponent(id)}/password`, { newPassword })
}
