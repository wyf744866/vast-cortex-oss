<script setup lang="ts">
import { ApiError } from '@/api/http'
import {
  ADMIN_PASSWORD_LENGTH_INVALID_MESSAGE,
  ADMIN_PASSWORD_MAX_LENGTH,
  ADMIN_PASSWORD_MIN_LENGTH,
  ADMIN_PASSWORD_NEW_PLACEHOLDER,
  ADMIN_PASSWORD_TOO_LONG_MESSAGE,
  ADMIN_PASSWORD_TOO_SHORT_MESSAGE,
  adminPasswordUtf8ByteLength,
} from '@/constants'
import { useAuthStore } from '@/stores/auth'
import { useIntegrationTokensStore } from '@/stores/integrationTokens'
import { NButton, NForm, NFormItem, NInput, NModal, useMessage } from 'naive-ui'
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'

const auth = useAuthStore()
const integrations = useIntegrationTokensStore()
const router = useRouter()
const message = useMessage()

const PASSWORD_MODAL_WIDTH = 420

const refreshing = ref(false)
const passwordOpen = ref(false)
const passwordSubmitting = ref(false)
const passwordError = ref('')
const oldPassword = ref('')
const newPassword = ref('')
const confirmPassword = ref('')

const roleLabel = computed(() => {
  if (auth.role === 'superadmin') {
    return '超级管理员'
  }
  if (auth.role === 'admin') {
    return '管理员'
  }
  if (auth.role === 'user') {
    return '用户'
  }
  return auth.role || '—'
})

function mapPasswordChangeError(raw: string): string {
  if (raw.includes('password_unchanged')) {
    return '新密码不能与原密码相同'
  }
  if (raw.includes('old_password_incorrect')) {
    return '原密码不正确'
  }
  if (raw.includes('password_length_invalid')) {
    return ADMIN_PASSWORD_LENGTH_INVALID_MESSAGE
  }
  return '原密码不正确或新密码不符合要求'
}

function resetPasswordForm(): void {
  oldPassword.value = ''
  newPassword.value = ''
  confirmPassword.value = ''
  passwordError.value = ''
}

function openPasswordEditor(): void {
  resetPasswordForm()
  passwordOpen.value = true
}

function closePasswordEditor(): void {
  passwordOpen.value = false
  resetPasswordForm()
}

async function onSubmitPassword(): Promise<void> {
  passwordError.value = ''
  if (oldPassword.value === '' || newPassword.value === '') {
    passwordError.value = '请输入原密码和新密码'
    return
  }
  const newPasswordBytes = adminPasswordUtf8ByteLength(newPassword.value)
  if (newPasswordBytes < ADMIN_PASSWORD_MIN_LENGTH) {
    passwordError.value = ADMIN_PASSWORD_TOO_SHORT_MESSAGE
    return
  }
  if (newPasswordBytes > ADMIN_PASSWORD_MAX_LENGTH) {
    passwordError.value = ADMIN_PASSWORD_TOO_LONG_MESSAGE
    return
  }
  if (newPassword.value === oldPassword.value) {
    passwordError.value = '新密码不能与原密码相同'
    return
  }
  if (newPassword.value !== confirmPassword.value) {
    passwordError.value = '两次输入的新密码不一致'
    return
  }
  passwordSubmitting.value = true
  try {
    await auth.changePassword(oldPassword.value, newPassword.value)
    message.success('密码已修改，请使用新密码重新登录')
    closePasswordEditor()
    integrations.clearAll()
    auth.logout()
    await router.push({ name: 'login' })
  } catch (err) {
    if (err instanceof ApiError && err.status === 400) {
      passwordError.value = mapPasswordChangeError(`${err.code} ${err.message}`)
      return
    }
    if (err instanceof Error) {
      if (
        err.message.includes('password_unchanged')
        || err.message.includes('old_password_incorrect')
        || err.message.includes('password_length_invalid')
      ) {
        passwordError.value = mapPasswordChangeError(err.message)
        return
      }
      passwordError.value = err.message
      return
    }
    passwordError.value = '修改密码失败'
  } finally {
    passwordSubmitting.value = false
  }
}

async function refreshProfile(): Promise<void> {
  refreshing.value = true
  try {
    await auth.refreshProfile()
    message.success('账户信息已刷新')
  } catch {
    message.error('刷新失败')
  } finally {
    refreshing.value = false
  }
}
</script>

<template>
  <div class="account-settings">
    <header class="header-section">
      <div>
        <h2 class="section-title">账户设置</h2>
        <p class="section-description">管理当前账户资料与身份信息。</p>
      </div>
      <NButton size="tiny" quaternary :loading="refreshing" @click="refreshProfile">
        刷新
      </NButton>
    </header>

    <section class="profile-card">
      <div class="profile-main">
        <div class="avatar">{{ auth.avatarInitial }}</div>
        <div class="profile-body">
          <div class="name-line">
            <span class="display-name">{{ auth.displayName || auth.username || '未设置' }}</span>
            <span class="role">{{ roleLabel }}</span>
          </div>
          <dl class="meta">
            <div class="meta-row">
              <dt>用户名</dt>
              <dd>{{ auth.username || '—' }}</dd>
            </div>
            <div class="meta-row">
              <dt>用户 ID</dt>
              <dd class="mono">{{ auth.userId || '—' }}</dd>
            </div>
          </dl>
        </div>
      </div>
    </section>

    <section class="security-card">
      <div class="security-row">
        <div>
          <div class="security-title">登录密码</div>
          <div class="security-desc">用于控制台登录。修改后需重新登录。</div>
        </div>
        <NButton size="small" secondary @click="openPasswordEditor">
          修改密码
        </NButton>
      </div>
    </section>

    <NModal
      v-model:show="passwordOpen"
      preset="card"
      title="修改密码"
      :style="{ width: `${PASSWORD_MODAL_WIDTH}px`, maxWidth: '92vw' }"
      :mask-closable="!passwordSubmitting"
      :auto-focus="false"
      @after-leave="resetPasswordForm"
    >
      <p class="password-hint">修改成功后需使用新密码重新登录。</p>
      <NForm label-placement="top" size="medium">
        <NFormItem label="原密码">
          <NInput
            v-model:value="oldPassword"
            type="password"
            show-password-on="click"
            autocomplete="current-password"
            placeholder="当前密码"
          />
        </NFormItem>
        <NFormItem label="新密码">
          <NInput
            v-model:value="newPassword"
            type="password"
            show-password-on="click"
            autocomplete="new-password"
            :placeholder="ADMIN_PASSWORD_NEW_PLACEHOLDER"
          />
        </NFormItem>
        <NFormItem
          label="确认新密码"
          :validation-status="passwordError ? 'error' : undefined"
          :feedback="passwordError"
        >
          <NInput
            v-model:value="confirmPassword"
            type="password"
            show-password-on="click"
            autocomplete="new-password"
            placeholder="再次输入新密码"
            @keyup.enter="onSubmitPassword"
          />
        </NFormItem>
      </NForm>
      <template #footer>
        <div class="password-actions">
          <NButton :disabled="passwordSubmitting" @click="closePasswordEditor">取消</NButton>
          <NButton type="primary" :loading="passwordSubmitting" @click="onSubmitPassword">
            确认修改
          </NButton>
        </div>
      </template>
    </NModal>
  </div>
</template>

<style scoped>
.account-settings {
  box-sizing: border-box;
  width: 100%;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.header-section {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding-right: 28px;
}
.section-title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--vc-text-strong, #333);
}
.section-description {
  margin: 6px 0 0;
  font-size: 13px;
  color: var(--vc-muted, #747480);
  line-height: 1.45;
}

.profile-card,
.security-card {
  width: 100%;
  box-sizing: border-box;
  border: 1px solid #e8eaed;
  border-radius: var(--vc-radius-card);
  background: #fff;
}
.profile-card {
  padding: 20px 22px;
}
.profile-main {
  display: flex;
  align-items: center;
  gap: 18px;
  min-width: 0;
}
.avatar {
  width: 64px;
  height: 64px;
  /* 特殊圆角豁免：圆形头像/指示点 */
  border-radius: 50%;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 24px;
  font-weight: 700;
  color: #fff;
  background: var(--vc-accent, #ef7f1e);
}
.profile-body {
  min-width: 0;
  flex: 1;
}
.name-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 14px;
}
.display-name {
  font-size: 18px;
  font-weight: 650;
  color: var(--vc-text-strong, #333);
}
.role {
  font-size: 12px;
  font-weight: 600;
  color: var(--vc-accent, #ef7f1e);
}
.meta {
  margin: 0;
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px 24px;
}
.meta-row {
  display: grid;
  grid-template-columns: 64px minmax(0, 1fr);
  gap: 8px;
  align-items: baseline;
}
.meta-row dt {
  margin: 0;
  font-size: 13px;
  color: var(--vc-muted, #747480);
}
.meta-row dd {
  margin: 0;
  font-size: 13px;
  font-weight: 500;
  color: var(--vc-text, #43485b);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 12px;
}

.security-card {
  padding: 4px 22px;
}
.security-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  min-height: 64px;
}
.security-title {
  font-size: 14px;
  font-weight: 650;
  color: var(--vc-text-strong, #333);
}
.security-desc {
  margin-top: 4px;
  font-size: 12px;
  color: var(--vc-muted, #747480);
  line-height: 1.4;
}
.password-hint {
  margin: 0 0 14px;
  font-size: 12px;
  color: var(--vc-muted, #747480);
  line-height: 1.4;
}
.password-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

@media (max-width: 640px) {
  .meta {
    grid-template-columns: 1fr;
  }
  .profile-main {
    align-items: flex-start;
  }
}
</style>
