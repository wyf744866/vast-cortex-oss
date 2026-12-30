<script setup lang="ts">
import UserAccountMenu from '@/components/UserAccountMenu.vue'
import { useSettingsModal } from '@/composables/useSettingsModal'
import { useSystemModels } from '@/composables/useSystemModels'
import vastMark from '@/assets/vast-mark.svg'
import { useAuthStore } from '@/stores/auth'
import { Books, Box, ChartBar, Code, Dashboard, Key, Plug, Robot, Target } from '@vicons/tabler'
import { NAlert, NIcon } from 'naive-ui'
import { computed, onMounted, type Component } from 'vue'
import { RouterLink, RouterView, useRoute, useRouter } from 'vue-router'

interface NavItem {
  key: string
  label: string
  to: string
  icon: Component
}

interface NavGroup {
  label: string
  items: NavItem[]
}

const router = useRouter()
const route = useRoute()
const { refresh, defaultPresent } = useSystemModels()
const auth = useAuthStore()
const { openSettings } = useSettingsModal()

const allNavGroups: NavGroup[] = [
  {
    label: '工作区',
    items: [
      { key: 'overview', label: '总览', to: '/overview', icon: Dashboard },
      { key: 'agents', label: 'Agents', to: '/agents', icon: Robot },
      { key: 'usage', label: '用量统计', to: '/usage', icon: ChartBar },
    ],
  },
  {
    label: '配置',
    items: [
      { key: 'models', label: '模型管理', to: '/models', icon: Box },
      { key: 'skills', label: 'Skill', to: '/skills', icon: Code },
      { key: 'knowledge', label: '知识库', to: '/knowledge', icon: Books },
      { key: 'mcp', label: 'MCP工具', to: '/mcp', icon: Plug },
      { key: 'evaluation', label: '评测系统', to: '/evaluation', icon: Target },
      { key: 'api-keys', label: 'API Keys', to: '/api-keys', icon: Key },
    ],
  },
]

/** 可见性跟路由 meta.roles 对齐；无 roles 的条目全员可见。 */
function routeVisibleToRole(routeName: string, role: string): boolean {
  const matched = router.getRoutes().find((r) => r.name === routeName)
  if (matched == null) {
    return true
  }
  const roles = matched.meta.roles
  if (!Array.isArray(roles) || roles.length === 0) {
    return true
  }
  return roles.includes(role)
}

const navGroups = computed(() => {
  const role = auth.role
  return allNavGroups
    .map((group) => {
      const items = group.items.filter((item) => routeVisibleToRole(item.key, role))
      return { ...group, items }
    })
    .filter((g) => g.items.length > 0)
})

const activeKey = computed(() => {
  const name = route.name
  if (name === 'knowledge-detail') {
    return 'knowledge'
  }
  if (name === 'knowledge-qa' || name === 'agent-definition-edit') {
    return 'agents'
  }
  if (typeof name === 'string') {
    return name
  }
  return 'overview'
})

const pageCrumb = computed(() => {
  if (route.name === 'knowledge-detail') {
    const key = route.params.key
    if (typeof key === 'string' && key !== '') {
      return `知识库 / ${key}`
    }
    return '知识库 / 详情'
  }
  if (route.name === 'knowledge-qa') {
    return 'Agents / 知识检索'
  }
  if (route.name === 'agent-definition-edit') {
    const agentId = route.params.agentId
    if (typeof agentId === 'string' && agentId !== '') {
      return `智能体管理 / ${agentId}`
    }
    return '智能体管理 / 编辑'
  }
  for (const g of navGroups.value) {
    for (const item of g.items) {
      if (item.key === activeKey.value) {
        return item.label
      }
    }
  }
  return '海量智能中枢'
})

const showAgentBanner = computed(() => !defaultPresent())
const showEmbeddingBanner = computed(() => false)

onMounted(() => {
  void refresh()
  void auth.refreshProfile().catch(() => {
    // 401 由 http 拦截器处理
  })
})

function goAgents(): void {
  void router.push({ name: 'agents-chat' })
}
</script>

<template>
  <div class="dash">
    <aside class="rail">
      <div class="rail-top">
        <div class="rail-brand">
          <img class="logo-mark" :src="vastMark" alt="海量数据" width="32" height="32" />
          <div class="logo-copy">
            <div class="logo-text">海量智能中枢</div>
            <div class="logo-sub">VastCortex</div>
          </div>
        </div>

        <button type="button" class="agents-entry" @click="goAgents">
          <span class="agents-entry-arrow" aria-hidden="true">
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
              <path d="M15 18l-6-6 6-6" stroke-linecap="round" stroke-linejoin="round" />
            </svg>
          </span>
          <span>测一测</span>
        </button>

        <nav class="nav">
          <div v-for="group in navGroups" :key="group.label" class="nav-group">
            <div class="nav-label">{{ group.label }}</div>
            <RouterLink
              v-for="item in group.items"
              :key="item.key"
              :to="item.to"
              class="nav-item"
              :class="{ active: activeKey === item.key }"
            >
              <NIcon class="nav-item-icon" :component="item.icon" :size="18" />
              <span class="nav-item-label">{{ item.label }}</span>
            </RouterLink>
          </div>
        </nav>
      </div>

      <div class="rail-bottom">
        <UserAccountMenu />
      </div>
    </aside>

    <section class="main">
      <header class="topbar">
        <div class="crumbs">
          <span class="crumb">海量智能中枢</span>
          <span class="sep">/</span>
          <span class="crumb-current">{{ pageCrumb }}</span>
        </div>
      </header>

      <div class="content">
        <NAlert
          v-if="auth.showPasswordChangeHint"
          type="warning"
          title="建议修改默认密码"
          closable
          style="margin-bottom: 16px"
          :bordered="false"
          @close="auth.dismissPasswordHint()"
        >
          当前仍在使用初始默认密码，请在系统设置 → 账户设置中修改。本次会话关闭后不再提示。
          <button type="button" class="hint-link" @click="openSettings('account')">去修改</button>
        </NAlert>
        <NAlert
          v-if="showAgentBanner"
          type="warning"
          title="未指定系统对话模型"
          style="margin-bottom: 16px"
          :bordered="false"
        >
          请在「模型管理」中指定系统对话模型。未指定时 Agents 不可用。
        </NAlert>
        <NAlert
          v-if="showEmbeddingBanner"
          type="warning"
          title="知识库不可用：未激活 Embedding 模型"
          style="margin-bottom: 16px"
          :bordered="false"
        >
          请在「模型」中配置并激活 Embedding。无向量模型时无法正常构建与检索语料索引。
        </NAlert>
        <RouterView />
      </div>
    </section>
  </div>
</template>

<style scoped>
.dash {
  display: grid;
  grid-template-columns: 256px minmax(0, 1fr);
  height: 100vh;
  overflow: hidden;
  background: #f3f4f6;
}
.rail {
  display: flex;
  flex-direction: column;
  background: #eceef1;
  border-right: 1px solid #dfe2e6;
  min-height: 0;
  overflow: hidden;
}
.rail-top {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 18px 14px 16px;
}
.rail-brand {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 2px 8px 18px;
}
.logo-mark {
  width: 32px;
  height: 32px;
  display: block;
  object-fit: contain;
  flex-shrink: 0;
}
.logo-text {
  font-size: 14px;
  font-weight: 650;
  color: var(--vc-text-strong);
}
.logo-sub {
  margin-top: 2px;
  font-size: 11px;
  color: #8b909a;
}
.nav-group {
  margin-bottom: 20px;
}
.nav-group:last-child {
  margin-bottom: 0;
}
.agents-entry {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  border: 1px solid transparent;
  border-radius: var(--vc-radius-control);
  background: linear-gradient(
    135deg,
    var(--vc-brand-bright) 0%,
    var(--vc-brand-mid) 52%,
    var(--vc-brand) 100%
  );
  padding: 10px 12px;
  margin: 0 0 20px;
  cursor: pointer;
  font: inherit;
  font-size: 13px;
  font-weight: 600;
  color: #fff;
}
.agents-entry-arrow {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: rgba(255, 255, 255, 0.85);
  flex-shrink: 0;
}
.agents-entry:hover {
  filter: brightness(1.05);
}
.agents-entry:hover .agents-entry-arrow {
  color: #fff;
}
.nav-label {
  padding: 2px 12px 8px;
  font-size: 11px;
  font-weight: 650;
  letter-spacing: 0.06em;
  text-transform: uppercase;
  color: #8b909a;
}
.nav-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 12px;
  border-radius: var(--vc-radius-control);
  font-size: 13px;
  font-weight: 550;
  color: var(--vc-text);
  margin-bottom: 4px;
}
.nav-item-icon {
  flex-shrink: 0;
  color: #8b909a;
}
.nav-item-label {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.nav-item:hover {
  background: var(--vc-accent-wash);
  color: var(--vc-text-strong);
}
.nav-item:hover .nav-item-icon {
  color: var(--vc-accent);
}
.nav-item.active {
  background: var(--vc-accent-wash-lg);
  color: var(--vc-accent);
  font-weight: 650;
  box-shadow: none;
}
.nav-item.active .nav-item-icon {
  color: var(--vc-accent);
}
.rail-bottom {
  flex-shrink: 0;
  border-top: 1px solid #dfe2e6;
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.main {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  background: #f7f8fa;
}
.topbar {
  height: 48px;
  display: flex;
  align-items: center;
  padding: 0 24px;
  border-bottom: 1px solid #e6e8ec;
  background: rgba(247, 248, 250, 0.92);
  backdrop-filter: blur(8px);
}
.crumbs {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  min-width: 0;
}
.crumb {
  color: #8b909a;
}
.sep {
  color: #c0c4cc;
}
.crumb-current {
  font-weight: 600;
  color: var(--vc-text-strong);
}
.content {
  flex: 1;
  overflow: auto;
  padding: 24px;
}
@media (max-width: 900px) {
  .dash {
    grid-template-columns: 1fr;
    height: auto;
    min-height: 100vh;
    overflow: visible;
  }
  .rail {
    border-right: 0;
    border-bottom: 1px solid #dfe2e6;
    overflow: visible;
  }
}
.hint-link {
  border: 0;
  background: transparent;
  padding: 0;
  margin: 0;
  font: inherit;
  font-weight: 600;
  color: var(--vc-accent, #ef7f1e);
  cursor: pointer;
  text-decoration: underline;
}
</style>
