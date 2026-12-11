<script setup lang="ts">
import AccountSettingsPanel from '@/components/AccountSettingsPanel.vue'
import UsersView from '@/views/UsersView.vue'
import { useSettingsModal, type SettingsTab } from '@/composables/useSettingsModal'
import { useAuthStore } from '@/stores/auth'
import { NModal } from 'naive-ui'
import { computed } from 'vue'

interface TabItem {
  key: SettingsTab
  label: string
  adminOnly?: boolean
}

const auth = useAuthStore()
const { open, activeTab, closeSettings } = useSettingsModal()

const allTabs: TabItem[] = [
  { key: 'account', label: '账户设置' },
  { key: 'users', label: '用户管理', adminOnly: true },
]

const tabs = computed(() => {
  if (auth.isAdminOrAbove) {
    return allTabs
  }
  return allTabs.filter((tab) => tab.adminOnly !== true)
})

function selectTab(key: SettingsTab): void {
  activeTab.value = key
}

function onUpdateShow(show: boolean): void {
  if (!show) {
    closeSettings()
  }
}
</script>

<template>
  <NModal
    :show="open"
    :mask-closable="true"
    :auto-focus="false"
    display-directive="show"
    transform-origin="center"
    @update:show="onUpdateShow"
  >
    <div class="settings-modal" role="dialog" aria-label="系统设置">
      <button type="button" class="settings-close" aria-label="关闭设置" @click="closeSettings">
        ×
      </button>
      <div class="settings-container">
        <aside class="settings-sider">
          <div class="settings-sider-nav">
            <button
              v-for="tab in tabs"
              :key="tab.key"
              type="button"
              class="sider-item"
              :class="{ active: activeTab === tab.key }"
              @click="selectTab(tab.key)"
            >
              {{ tab.label }}
            </button>
          </div>
        </aside>
        <div class="settings-content-wrapper">
          <div class="settings-content">
            <AccountSettingsPanel v-if="activeTab === 'account'" />
            <UsersView v-else-if="activeTab === 'users'" />
          </div>
        </div>
      </div>
    </div>
  </NModal>
</template>

<style scoped>
.settings-modal {
  position: relative;
  width: min(1080px, 94vw);
  max-height: min(860px, 86vh);
  background: #fff;
  border-radius: var(--vc-radius-card);
  border: 1px solid var(--vc-border, #d5d7db);
  box-shadow: 0 24px 56px rgba(67, 72, 91, 0.2);
  overflow: hidden;
}
.settings-close {
  position: absolute;
  top: 14px;
  right: 16px;
  z-index: 2;
  width: 32px;
  height: 32px;
  border: 0;
  border-radius: var(--vc-radius-control);
  background: transparent;
  font-size: 22px;
  line-height: 1;
  color: #8b909a;
  cursor: pointer;
}
.settings-close:hover {
  background: rgba(67, 72, 91, 0.06);
  color: var(--vc-text-strong, #333);
}
.settings-container {
  display: flex;
  min-height: 600px;
  max-height: min(860px, 86vh);
}
.settings-sider {
  width: 188px;
  flex-shrink: 0;
  padding: 32px 14px 20px;
  border-right: 1px solid #e8eaed;
  background: linear-gradient(180deg, #f7f8fa 0%, #f3f4f6 100%);
}
.settings-sider-nav {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.sider-item {
  display: block;
  width: 100%;
  border: 0;
  border-radius: var(--vc-radius-control);
  background: transparent;
  padding: 11px 14px;
  text-align: left;
  font: inherit;
  font-size: 14px;
  font-weight: 500;
  color: var(--vc-text, #43485b);
  cursor: pointer;
  transition: background 0.12s ease, color 0.12s ease;
}
.sider-item:hover {
  background: rgba(67, 72, 91, 0.06);
}
.sider-item.active {
  background: #fff;
  color: var(--vc-accent, #ef7f1e);
  font-weight: 650;
  box-shadow: 0 1px 3px rgba(67, 72, 91, 0.08);
}
.settings-content-wrapper {
  flex: 1;
  min-width: 0;
  overflow: auto;
  background: #fff;
}
.settings-content {
  box-sizing: border-box;
  width: 100%;
  min-width: 0;
  min-height: 100%;
  padding: 28px 32px 28px 28px;
}
@media (max-width: 720px) {
  .settings-container {
    flex-direction: column;
    min-height: 0;
  }
  .settings-sider {
    width: 100%;
    border-right: 0;
    border-bottom: 1px solid var(--vc-border, #d5d7db);
    padding: 40px 12px 10px;
  }
  .settings-sider-nav {
    flex-direction: row;
    flex-wrap: wrap;
  }
}
</style>
