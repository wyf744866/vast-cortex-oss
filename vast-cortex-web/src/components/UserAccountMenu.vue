<script setup lang="ts">
import { useSettingsModal } from '@/composables/useSettingsModal'
import { useAuthStore } from '@/stores/auth'
import { useIntegrationTokensStore } from '@/stores/integrationTokens'
import { NPopover } from 'naive-ui'
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'

const MENU_WIDTH = 240
const CHEVRON_ICON_PX = 12
const ROLE_LABEL_SUPERADMIN = '超级管理员'
const ROLE_LABEL_ADMIN = '管理员'
const ROLE_LABEL_USER = '用户'
const ROLE_LABEL_FALLBACK = '—'

const auth = useAuthStore()
const integrations = useIntegrationTokensStore()
const router = useRouter()
const { openSettings } = useSettingsModal()

const menuOpen = ref(false)

/** 与账户设置面板口径一致 */
const roleLabel = computed(() => {
  if (auth.role === 'superadmin') {
    return ROLE_LABEL_SUPERADMIN
  }
  if (auth.role === 'admin') {
    return ROLE_LABEL_ADMIN
  }
  if (auth.role === 'user') {
    return ROLE_LABEL_USER
  }
  if (auth.role !== '') {
    return auth.role
  }
  return ROLE_LABEL_FALLBACK
})

function onMenuShow(show: boolean): void {
  menuOpen.value = show
}

function openSystemSettings(): void {
  menuOpen.value = false
  openSettings('account')
}

function onLogout(): void {
  menuOpen.value = false
  integrations.clearAll()
  auth.logout()
  void router.push({ name: 'login' })
}
</script>

<template>
  <div class="user-account">
    <NPopover
      :show="menuOpen"
      placement="top-start"
      trigger="click"
      :width="MENU_WIDTH"
      @update:show="onMenuShow"
    >
      <template #trigger>
        <button
          type="button"
          class="user-chip"
          :class="{ 'is-open': menuOpen }"
          :aria-expanded="menuOpen"
          aria-haspopup="menu"
        >
          <span class="avatar">{{ auth.avatarInitial }}</span>
          <span class="user-meta">
            <span class="user-name-row">
              <span class="user-name">{{ auth.displayName }}</span>
              <svg
                class="user-chevron"
                viewBox="0 0 24 24"
                :width="CHEVRON_ICON_PX"
                :height="CHEVRON_ICON_PX"
                fill="none"
                stroke="currentColor"
                stroke-width="2.25"
                stroke-linecap="round"
                stroke-linejoin="round"
                aria-hidden="true"
              >
                <path d="m6 9 6 6 6-6" />
              </svg>
            </span>
            <span class="user-sub">{{ roleLabel }}</span>
          </span>
        </button>
      </template>

      <div class="user-menu">
        <div class="menu-head">
          <div class="menu-name">{{ auth.displayName }}</div>
          <div class="menu-sub">{{ roleLabel }}</div>
        </div>
        <div class="menu-list">
          <button type="button" class="menu-item" @click="openSystemSettings">系统设置</button>
          <div class="menu-sep" />
          <button type="button" class="menu-item menu-item-danger" @click="onLogout">退出登录</button>
        </div>
      </div>
    </NPopover>
  </div>
</template>

<style scoped>
.user-account {
  width: 100%;
}
.user-chip {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 10px;
  border: 0;
  border-radius: var(--vc-radius-control);
  background: transparent;
  padding: 8px;
  cursor: pointer;
  text-align: left;
  font: inherit;
  color: inherit;
}
.user-chip:hover {
  background: rgba(255, 255, 255, 0.75);
}
.avatar {
  width: 30px;
  height: 30px;
  /* 特殊圆角豁免：圆形头像/指示点 */
  border-radius: 50%;
  background: var(--vc-accent);
  color: #fff;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
  font-size: 13px;
  flex-shrink: 0;
}
.user-meta {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-width: 0;
}
.user-name-row {
  display: flex;
  min-width: 0;
  align-items: center;
  gap: 4px;
}
.user-name {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 13px;
  font-weight: 600;
  color: var(--vc-text-strong);
}
.user-chevron {
  flex-shrink: 0;
  color: #9aa3ad;
  transition:
    transform 0.15s ease,
    color 0.15s ease;
}
.user-chip:hover .user-chevron,
.user-chip.is-open .user-chevron {
  color: #6b7280;
}
.user-chip.is-open .user-chevron {
  transform: rotate(180deg);
}
.user-sub {
  font-size: 11px;
  color: #8b909a;
}

.user-menu {
  padding: 2px 0;
}
.menu-head {
  padding: 4px 8px 10px;
}
.menu-name {
  font-size: 14px;
  font-weight: 650;
  color: var(--vc-text-strong);
  line-height: 1.3;
}
.menu-sub {
  margin-top: 2px;
  font-size: 12px;
  color: var(--vc-muted);
}
.menu-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.menu-item {
  display: block;
  width: 100%;
  border: 0;
  border-radius: var(--vc-radius-dense);
  background: transparent;
  padding: 8px;
  margin: 0;
  text-align: left;
  font: inherit;
  font-size: 13px;
  font-weight: 500;
  color: var(--vc-text-strong);
  cursor: pointer;
}
.menu-item:hover {
  background: rgba(67, 72, 91, 0.06);
}
.menu-item-danger {
  color: #dc2626;
}
.menu-item-danger:hover {
  background: rgb(239 68 68 / 0.1);
}
.menu-sep {
  height: 1px;
  margin: 4px;
  background: #e6e8ec;
}
</style>
