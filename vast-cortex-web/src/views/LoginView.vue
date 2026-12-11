<script setup lang="ts">
import { ApiError } from '@/api/http'
import hdLogo from '@/assets/hd_logo.svg'
import { PASSWORD_HINT_TOAST_MS } from '@/constants'
import { useAuthStore } from '@/stores/auth'
import { NButton, NForm, NFormItem, NInput, useMessage } from 'naive-ui'
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()
const message = useMessage()

const username = ref('admin')
const password = ref('')
const submitting = ref(false)
const localError = ref('')

async function onSubmit(): Promise<void> {
  localError.value = ''
  submitting.value = true
  try {
    await auth.login(username.value, password.value)
    message.success('登录成功')
    if (auth.passwordChangeRecommended) {
      message.warning('当前仍为默认密码，建议尽快在账号菜单中修改', {
        duration: PASSWORD_HINT_TOAST_MS,
      })
    }
    const redirect = route.query.redirect
    if (typeof redirect === 'string' && redirect.startsWith('/')) {
      await router.replace(redirect)
      return
    }
    await router.replace({ name: 'overview' })
  } catch (err) {
    if (err instanceof ApiError && (err.status === 401 || err.code === 'admin_unauthorized')) {
      localError.value = '用户名或密码错误'
    } else if (err instanceof Error) {
      localError.value = err.message
    } else {
      localError.value = '登录失败'
    }
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <div class="login-atmosphere" aria-hidden="true" />
    <div class="login-panel">
      <img class="brand-logo" :src="hdLogo" alt="海量数据 VastData" width="159" height="48" />
      <h1 class="brand">Vast智能中枢</h1>
      <p class="hint">使用账号登录控制台。</p>
      <NForm class="form" @submit.prevent="onSubmit">
        <NFormItem label="用户名">
          <NInput
            v-model:value="username"
            placeholder="admin"
            size="large"
            autocomplete="username"
            @keyup.enter="onSubmit"
          />
        </NFormItem>
        <NFormItem
          label="密码"
          :validation-status="localError ? 'error' : undefined"
          :feedback="localError"
        >
          <NInput
            v-model:value="password"
            type="password"
            show-password-on="click"
            placeholder="密码"
            size="large"
            autocomplete="current-password"
            @keyup.enter="onSubmit"
          />
        </NFormItem>
        <NButton type="primary" block size="large" :loading="submitting" attr-type="submit">
          进入控制台
        </NButton>
      </NForm>
    </div>
  </div>
</template>

<style scoped>
.login-page {
  position: relative;
  min-height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 32px 24px;
  overflow: hidden;
  background: var(--vc-bg);
}
.login-atmosphere {
  position: absolute;
  inset: 0;
  background:
    radial-gradient(900px 480px at 12% -8%, var(--vc-accent-wash-xl) 0%, transparent 55%),
    radial-gradient(700px 420px at 92% 8%, var(--vc-info-soft) 0%, transparent 50%),
    linear-gradient(180deg, #f8f9fb 0%, var(--vc-bg) 48%, #eef0f3 100%);
  pointer-events: none;
}
.login-panel {
  position: relative;
  z-index: 1;
  width: min(440px, 100%);
  padding: 40px 36px 36px;
  background: var(--vc-surface);
  border: 1px solid var(--vc-border);
  border-top: 3px solid var(--vc-accent);
  border-radius: var(--vc-radius-card);
  box-shadow: 0 18px 48px rgba(67, 72, 91, 0.08);
}
.brand-logo {
  display: block;
  height: 36px;
  width: auto;
  margin: 0 0 12px;
}
.brand {
  margin: 0;
  font-size: 22px;
  line-height: 1.3;
  font-weight: 650;
  color: var(--vc-text-strong);
  letter-spacing: 0.01em;
}
.hint {
  margin: 16px 0 0;
  color: var(--vc-muted);
  font-size: 13px;
  line-height: 1.55;
}
.form {
  margin-top: 24px;
}
</style>
