import { createRouter, createWebHistory } from 'vue-router'
import { CONSOLE_BASE } from '@/constants'
import { useAuthStore } from '@/stores/auth'
import ConsoleLayout from '@/layouts/ConsoleLayout.vue'
import LoginView from '@/views/LoginView.vue'
import AgentsView from '@/views/AgentsView.vue'
import AgentListView from '@/views/AgentListView.vue'
import AgentDefinitionEditView from '@/views/AgentDefinitionEditView.vue'
import KnowledgeQaWorkbenchView from '@/views/KnowledgeQaWorkbenchView.vue'
import OverviewView from '@/views/OverviewView.vue'
import ModelsView from '@/views/ModelsView.vue'
import SkillsView from '@/views/SkillsView.vue'
import SkillDetailView from '@/views/SkillDetailView.vue'
import KnowledgeView from '@/views/KnowledgeView.vue'
import KnowledgeCorpusDetailView from '@/views/KnowledgeCorpusDetailView.vue'
import McpView from '@/views/McpView.vue'
import EvaluationView from '@/views/EvaluationView.vue'
import ApiKeysView from '@/views/ApiKeysView.vue'
import UsageAuditView from '@/views/UsageAuditView.vue'

const router = createRouter({
  history: createWebHistory(CONSOLE_BASE),
  routes: [
    {
      path: '/login',
      name: 'login',
      component: LoginView,
      meta: { public: true },
    },
    {
      path: '/agents/chat',
      name: 'agents-chat',
      component: AgentsView,
    },
    {
      path: '/',
      component: ConsoleLayout,
      children: [
        { path: '', redirect: '/overview' },
        { path: 'overview', name: 'overview', component: OverviewView },
        { path: 'agents', name: 'agents', component: AgentListView },
        { path: 'usage', name: 'usage', component: UsageAuditView },
        {
          path: 'agents/:agentId/edit',
          name: 'agent-definition-edit',
          component: AgentDefinitionEditView,
          meta: { roles: ['admin', 'superadmin'] },
        },
        { path: 'agents/knowledge-qa', name: 'knowledge-qa', component: KnowledgeQaWorkbenchView },
        { path: 'agents/definitions', name: 'agent-definitions', redirect: { name: 'agents' } },
        { path: 'models', name: 'models', component: ModelsView, meta: { roles: ['admin', 'superadmin'] } },
        { path: 'skills', name: 'skills', component: SkillsView },
        { path: 'skills/:name', name: 'skill-detail', component: SkillDetailView },
        { path: 'knowledge', name: 'knowledge', component: KnowledgeView },
        {
          path: 'knowledge/:key',
          name: 'knowledge-detail',
          component: KnowledgeCorpusDetailView,
        },
        { path: 'mcp', name: 'mcp', component: McpView },
        {
          path: 'evaluation',
          name: 'evaluation',
          component: EvaluationView,
          meta: { roles: ['admin', 'superadmin'] },
        },
        {
          path: 'api-keys',
          name: 'api-keys',
          component: ApiKeysView,
          meta: { roles: ['admin', 'superadmin'] },
        },
      ],
    },
  ],
})

router.beforeEach((to) => {
  const auth = useAuthStore()
  if (to.meta.public === true) {
    if (auth.isAuthenticated && to.name === 'login') {
      return { name: 'overview' }
    }
    return true
  }
  if (!auth.isAuthenticated) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  const roles = to.meta.roles
  if (Array.isArray(roles) && roles.length > 0) {
    if (!roles.includes(auth.role)) {
      return { name: 'overview' }
    }
  }
  return true
})

export default router