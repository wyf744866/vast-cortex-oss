import { computed, ref, type Ref } from 'vue'

export type SettingsTab = 'account' | 'users'

const open = ref(false)
const activeTab = ref<SettingsTab>('account')

export function useSettingsModal(): {
  open: Ref<boolean>
  activeTab: Ref<SettingsTab>
  isOpen: Ref<boolean>
  openSettings: (tab?: SettingsTab) => void
  closeSettings: () => void
} {
  function openSettings(tab: SettingsTab = 'account'): void {
    activeTab.value = tab
    open.value = true
  }

  function closeSettings(): void {
    open.value = false
  }

  return {
    open,
    activeTab,
    isOpen: computed(() => open.value),
    openSettings,
    closeSettings,
  }
}
