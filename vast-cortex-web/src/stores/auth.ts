import { changePassword as changePasswordApi, fetchMe, login as loginApi, type UserRole } from '@/api/auth'
import {
  PASSWORD_HINT_DISMISSED_KEY,
  TOKEN_STORAGE_KEY,
  USERNAME_STORAGE_KEY,
} from '@/constants'
import { defineStore } from 'pinia'
import { computed, ref } from 'vue'

const ROLE_STORAGE_KEY = 'vast-cortex-role'
const DISPLAY_NAME_STORAGE_KEY = 'vast-cortex-display-name'
const USER_ID_STORAGE_KEY = 'vast-cortex-user-id'

/** 仅展示用：读 JWT payload.sub，不做验签。 */
function subjectFromJwt(jwt: string): string {
  const parts = jwt.split('.')
  if (parts.length < 2) {
    return ''
  }
  try {
    const normalized = parts[1].replace(/-/g, '+').replace(/_/g, '/')
    const padded = normalized + '='.repeat((4 - (normalized.length % 4)) % 4)
    const json = atob(padded)
    const payload = JSON.parse(json) as { sub?: unknown }
    if (typeof payload.sub === 'string') {
      return payload.sub.trim()
    }
    return ''
  } catch {
    return ''
  }
}

function readStoredUsername(tokenValue: string): string {
  const stored = sessionStorage.getItem(USERNAME_STORAGE_KEY)
  if (stored != null && stored !== '') {
    return stored
  }
  if (tokenValue === '') {
    return ''
  }
  const fromJwt = subjectFromJwt(tokenValue)
  if (fromJwt !== '') {
    sessionStorage.setItem(USERNAME_STORAGE_KEY, fromJwt)
  }
  return fromJwt
}

function readHintDismissed(): boolean {
  return sessionStorage.getItem(PASSWORD_HINT_DISMISSED_KEY) === '1'
}

export const useAuthStore = defineStore('auth', () => {
  const token = ref(sessionStorage.getItem(TOKEN_STORAGE_KEY) ?? '')
  const userId = ref(sessionStorage.getItem(USER_ID_STORAGE_KEY) ?? '')
  const username = ref(readStoredUsername(token.value))
  const displayNameRef = ref(sessionStorage.getItem(DISPLAY_NAME_STORAGE_KEY) ?? '')
  const role = ref<UserRole | ''>((sessionStorage.getItem(ROLE_STORAGE_KEY) as UserRole | null) ?? '')
  const passwordChangeRecommended = ref(false)
  const passwordHintDismissed = ref(readHintDismissed())

  const isAuthenticated = computed(() => token.value !== '')

  const displayName = computed(() => {
    if (displayNameRef.value !== '') {
      return displayNameRef.value
    }
    return username.value
  })

  const avatarInitial = computed(() => {
    if (displayName.value === '') {
      return '?'
    }
    return displayName.value.slice(0, 1)
  })

  const isAdminOrAbove = computed(() => role.value === 'admin' || role.value === 'superadmin')
  const isSuperadmin = computed(() => role.value === 'superadmin')

  const showPasswordChangeHint = computed(
    () => passwordChangeRecommended.value && !passwordHintDismissed.value,
  )

  function setToken(value: string): void {
    token.value = value
    if (value === '') {
      sessionStorage.removeItem(TOKEN_STORAGE_KEY)
      return
    }
    sessionStorage.setItem(TOKEN_STORAGE_KEY, value)
  }

  function setUsername(value: string): void {
    username.value = value
    if (value === '') {
      sessionStorage.removeItem(USERNAME_STORAGE_KEY)
      return
    }
    sessionStorage.setItem(USERNAME_STORAGE_KEY, value)
  }

  function setDisplayName(value: string): void {
    displayNameRef.value = value
    if (value === '') {
      sessionStorage.removeItem(DISPLAY_NAME_STORAGE_KEY)
      return
    }
    sessionStorage.setItem(DISPLAY_NAME_STORAGE_KEY, value)
  }

  function setRole(value: UserRole | ''): void {
    role.value = value
    if (value === '') {
      sessionStorage.removeItem(ROLE_STORAGE_KEY)
      return
    }
    sessionStorage.setItem(ROLE_STORAGE_KEY, value)
  }

  function setUserId(value: string): void {
    userId.value = value
    if (value === '') {
      sessionStorage.removeItem(USER_ID_STORAGE_KEY)
      return
    }
    sessionStorage.setItem(USER_ID_STORAGE_KEY, value)
  }

  function setPasswordChangeRecommended(value: boolean): void {
    passwordChangeRecommended.value = value
    if (!value) {
      passwordHintDismissed.value = false
      sessionStorage.removeItem(PASSWORD_HINT_DISMISSED_KEY)
    }
  }

  function dismissPasswordHint(): void {
    passwordHintDismissed.value = true
    sessionStorage.setItem(PASSWORD_HINT_DISMISSED_KEY, '1')
  }

  function clearToken(): void {
    setToken('')
    setUsername('')
    setDisplayName('')
    setRole('')
    setUserId('')
    passwordChangeRecommended.value = false
    passwordHintDismissed.value = false
    sessionStorage.removeItem(PASSWORD_HINT_DISMISSED_KEY)
  }

  async function login(usernameInput: string, password: string): Promise<void> {
    const trimmedUser = usernameInput.trim()
    if (trimmedUser === '' || password === '') {
      throw new Error('请输入用户名和密码')
    }
    const result = await loginApi(trimmedUser, password)
    setToken(result.accessToken)
    setUsername(trimmedUser)
    sessionStorage.removeItem(PASSWORD_HINT_DISMISSED_KEY)
    passwordHintDismissed.value = false
    setPasswordChangeRecommended(result.passwordChangeRecommended === true)
    await refreshProfile()
  }

  async function refreshProfile(): Promise<void> {
    const me = await fetchMe()
    if (me.id) {
      setUserId(me.id)
    }
    if (me.username !== '') {
      setUsername(me.username)
    }
    if (me.displayName) {
      setDisplayName(me.displayName)
    }
    if (me.role) {
      setRole(me.role)
    }
    setPasswordChangeRecommended(me.passwordChangeRecommended === true)
  }

  async function changePassword(oldPassword: string, newPassword: string): Promise<boolean> {
    const result = await changePasswordApi(oldPassword, newPassword)
    return result.reloginRequired === true
  }

  function logout(): void {
    clearToken()
  }

  return {
    token,
    userId,
    username,
    role,
    displayName,
    avatarInitial,
    isAuthenticated,
    isAdminOrAbove,
    isSuperadmin,
    passwordChangeRecommended,
    showPasswordChangeHint,
    setToken,
    clearToken,
    setPasswordChangeRecommended,
    dismissPasswordHint,
    refreshProfile,
    changePassword,
    login,
    logout,
  }
})
