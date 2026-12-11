<script setup lang="ts">
import { ApiError } from '@/api/http'
import {
  createModel,
  deleteModel,
  listModels,
  testModel,
  updateModel,
} from '@/api/models'
import {
  createProvider,
  deleteProvider,
  listProviders,
  updateProvider,
  type LlmProviderItem,
} from '@/api/providers'
import {
  createSystemModel,
  listSystemModels,
  type SystemModelAssignment,
} from '@/api/systemModels'
import ChatAliasCreateDialog from '@/components/ChatAliasCreateDialog.vue'
import DashboardPage from '@/components/DashboardPage.vue'
import ModelFormDialog from '@/components/ModelFormDialog.vue'
import ModelsSetupChecklist from '@/components/ModelsSetupChecklist.vue'
import ProviderFormDialog from '@/components/ProviderFormDialog.vue'
import ProviderModelPanel from '@/components/ProviderModelPanel.vue'
import ProjectModelOverrideEditor from '@/components/ProjectModelOverrideEditor.vue'
import SystemModelCards from '@/components/SystemModelCards.vue'
import { useSystemModels } from '@/composables/useSystemModels'
import type { LlmModel, ModelCreateBody, ModelUpdateBody } from '@/types/admin'
import {
  parseExpandProviderId,
  parseModelsTab,
  type ModelsTabKey,
} from '@/utils/modelsTabQuery'
import {
  computeModelsSetupProgress,
  pickProviderToExpand,
} from '@/utils/modelsSetupProgress'
import { SYSTEM_CHAT_ALIAS } from '@/utils/systemModelLabels'
import { apiKeyForWrite } from '@/utils/secretWrite'
import { useAuthStore } from '@/stores/auth'
import { Plus } from '@vicons/tabler'
import { NAlert, NButton, NIcon, NTabPane, NTabs, useDialog, useMessage } from 'naive-ui'
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'

const SETUP_DISMISSED_STORAGE_KEY = 'vast-cortex.models-setup.dismissed'
const SETUP_DISMISSED_STORAGE_VALUE = '1'
const HTTP_CONFLICT_STATUS = 409
const DUPLICATE_ALIAS_MESSAGE = '该场景名称已存在，请直接编辑现有项'

type RowAction = 'test' | 'delete'
type ChecklistStepId = 'provider' | 'chat-model' | 'system-chat'

interface ChatAliasSubmit {
  alias: string
  description: string
  requiresVision: boolean
}

interface ProviderSubmit {
  name: string
  baseUrl: string
  apiKey?: string
  headers?: Record<string, string>
}

const route = useRoute()
const router = useRouter()
const message = useMessage()
const dialog = useDialog()
const auth = useAuthStore()
const systemModels = useSystemModels()

const rows = ref<LlmModel[]>([])
const providers = ref<LlmProviderItem[]>([])
const assignments = ref<SystemModelAssignment[]>([])
const selectedModels = ref<Record<string, string>>({})
const selectedFallbacks = ref<Record<string, string[]>>({})
const expandedIds = ref<string[]>([])
const loading = ref(false)
const setupProgressReady = ref(false)
const modelDialogShow = ref(false)
const modelDialogMode = ref<'create' | 'edit'>('create')
const editingModel = ref<LlmModel | null>(null)
const createProviderId = ref<string | undefined>(undefined)
const providerDialogShow = ref(false)
const providerDialogMode = ref<'create' | 'edit'>('create')
const editingProvider = ref<LlmProviderItem | null>(null)
const aliasDialogShow = ref(false)
const busy = ref<{ id: string; action: RowAction } | null>(null)
const dismissed = ref(
  sessionStorage.getItem(SETUP_DISMISSED_STORAGE_KEY) === SETUP_DISMISSED_STORAGE_VALUE,
)

const activeTab = computed(() => parseModelsTab(route.query.tab))
const progress = computed(() =>
  computeModelsSetupProgress({
    providers: providers.value,
    models: rows.value,
    assignments: assignments.value,
  }),
)

watch(
  () => route.query.expand,
  (rawExpand) => {
    const providerId = parseExpandProviderId(rawExpand)
    if (providerId == null || expandedIds.value.includes(providerId)) {
      return
    }
    expandedIds.value = [...expandedIds.value, providerId]
  },
  { immediate: true },
)

async function load(): Promise<void> {
  loading.value = true
  try {
    const [modelRows, providerRows, assigned] = await Promise.all([
      listModels(),
      listProviders(),
      listSystemModels(),
    ])
    rows.value = modelRows
    providers.value = providerRows
    assignments.value = assigned

    const nextModels: Record<string, string> = {}
    const nextFallbacks: Record<string, string[]> = {}
    for (const row of assigned) {
      nextModels[row.alias] = row.modelId ?? ''
      if (row.kind === 'chat') {
        nextFallbacks[row.alias] = row.fallbacks == null ? [] : [...row.fallbacks]
      }
    }
    selectedModels.value = nextModels
    selectedFallbacks.value = nextFallbacks
  } catch (err) {
    message.error(err instanceof Error ? err.message : '加载模型失败')
  } finally {
    loading.value = false
    setupProgressReady.value = true
  }
}

function openCreateModel(providerId?: string): void {
  modelDialogMode.value = 'create'
  editingModel.value = null
  createProviderId.value = providerId
  modelDialogShow.value = true
}

function openEditModel(model: LlmModel): void {
  modelDialogMode.value = 'edit'
  editingModel.value = model
  createProviderId.value = undefined
  modelDialogShow.value = true
}

async function onModelSubmit(body: ModelCreateBody | ModelUpdateBody): Promise<void> {
  try {
    if (modelDialogMode.value === 'create') {
      await createModel(body as ModelCreateBody)
      message.success('已创建')
    } else if (editingModel.value != null) {
      await updateModel(
        editingModel.value.id,
        body as ModelUpdateBody,
        editingModel.value.modelType,
      )
      message.success('已更新')
    }
    modelDialogShow.value = false
    await load()
  } catch (err) {
    message.error(err instanceof Error ? err.message : '保存失败')
  }
}

async function onProviderSubmit(body: ProviderSubmit): Promise<void> {
  try {
    const payload: {
      name: string
      baseUrl: string
      apiKey?: string
      headers: Record<string, string>
    } = {
      name: body.name,
      baseUrl: body.baseUrl,
      headers: body.headers ?? {},
    }
    const apiKey = apiKeyForWrite(body.apiKey)
    if (apiKey != null) {
      payload.apiKey = apiKey
    }
    if (providerDialogMode.value === 'edit' && editingProvider.value != null) {
      await updateProvider(editingProvider.value.id, payload)
      message.success('已更新供应商')
    } else {
      await createProvider(payload)
      message.success('已添加供应商')
    }
    providerDialogShow.value = false
    await load()
  } catch (err) {
    message.error(err instanceof Error ? err.message : '保存供应商失败')
  }
}

function openCreateProvider(): void {
  providerDialogMode.value = 'create'
  editingProvider.value = null
  providerDialogShow.value = true
}

function openEditProvider(provider: LlmProviderItem): void {
  providerDialogMode.value = 'edit'
  editingProvider.value = provider
  providerDialogShow.value = true
}

async function removeProvider(providerId: string): Promise<void> {
  try {
    await deleteProvider(providerId)
    message.success('已删除供应商')
    await load()
  } catch (err) {
    message.error(err instanceof Error ? err.message : '删除供应商失败')
  }
}

async function onTest(model: LlmModel): Promise<void> {
  if (busy.value != null) {
    return
  }
  busy.value = { id: model.id, action: 'test' }
  const loadingMessage = message.loading('连通性测试中…', { duration: 0 })
  try {
    await testModel(model.id, model.modelType)
    loadingMessage.destroy()
    message.success('连通性测试通过')
    await load()
  } catch (err) {
    loadingMessage.destroy()
    if (err instanceof ApiError && err.code === 'llm_connectivity_failed') {
      message.error(err.message)
      await load()
      return
    }
    message.error(err instanceof Error ? err.message : '测试失败')
    await load()
  } finally {
    busy.value = null
  }
}

function onDelete(model: LlmModel): void {
  if (busy.value != null) {
    return
  }
  dialog.warning({
    title: '删除模型',
    content: `确认删除「${model.name}」？若已指定为系统模型，对应角色上的模型会被清空。`,
    positiveText: '删除',
    negativeText: '取消',
    onPositiveClick: async () => {
      busy.value = { id: model.id, action: 'delete' }
      try {
        await deleteModel(model.id, model.modelType)
        message.success('已删除')
        await load()
        await systemModels.refresh()
      } catch (err) {
        message.error(err instanceof Error ? err.message : '删除失败')
      } finally {
        busy.value = null
      }
    },
  })
}

function aliasExists(alias: string): boolean {
  if (alias === SYSTEM_CHAT_ALIAS) {
    return true
  }
  for (const assignment of assignments.value) {
    if (assignment.alias === alias) {
      return true
    }
  }
  return false
}

async function createChatAlias(form: ChatAliasSubmit): Promise<void> {
  if (aliasExists(form.alias)) {
    message.warning(DUPLICATE_ALIAS_MESSAGE)
    return
  }
  try {
    await createSystemModel(form.alias, {
      kind: 'chat',
      requiresVision: form.requiresVision,
      description: form.description === '' ? undefined : form.description,
      modelId: null,
      fallbacks: [],
    })
    aliasDialogShow.value = false
    message.success('已新增场景模型')
    await load()
    await systemModels.refresh()
  } catch (err) {
    if (err instanceof ApiError && err.status === HTTP_CONFLICT_STATUS) {
      message.warning(DUPLICATE_ALIAS_MESSAGE)
      return
    }
    message.error(err instanceof Error ? err.message : '新增场景模型失败')
  }
}

async function refreshSystemModels(): Promise<void> {
  await load()
  await systemModels.refresh()
}

function replaceModelsQuery(tab: ModelsTabKey, expand?: string): void {
  const query: { tab: ModelsTabKey; expand?: string } = { tab }
  if (expand != null && expand !== '') {
    query.expand = expand
  }
  void router.replace({ query })
}

function gotoProvidersWithSuggestedModel(): void {
  const providerId = pickProviderToExpand(providers.value, rows.value)
  replaceModelsQuery('providers', providerId ?? undefined)
}

function onChecklistNavigate(stepId: ChecklistStepId): void {
  if (stepId === 'provider') {
    replaceModelsQuery('providers')
    return
  }
  if (stepId === 'chat-model') {
    gotoProvidersWithSuggestedModel()
    return
  }
  replaceModelsQuery('system')
}

function onTabUpdate(tab: string | number): void {
  replaceModelsQuery(parseModelsTab(tab))
}

function onDismissChecklist(): void {
  sessionStorage.setItem(SETUP_DISMISSED_STORAGE_KEY, SETUP_DISMISSED_STORAGE_VALUE)
  dismissed.value = true
}

onMounted(() => {
  void load()
})
</script>

<template>
  <DashboardPage
    title="模型管理"
    description="配置大模型接入与系统能力，供 Agents/Chatbots 使用。"
  >
    <template #actions>
      <template v-if="auth.isSuperadmin">
        <NButton v-if="activeTab === 'providers'" type="primary" @click="openCreateProvider">
          <template #icon><NIcon :component="Plus" /></template>
          添加供应商
        </NButton>
        <NButton v-else type="primary" @click="aliasDialogShow = true">
          <template #icon><NIcon :component="Plus" /></template>
          新增场景模型
        </NButton>
      </template>
    </template>

    <NAlert
      v-if="!auth.isSuperadmin"
      type="info"
      :bordered="false"
      style="margin-bottom: 16px"
    >
      模型供应商与系统模型仅超级管理员可修改，当前为只读。
    </NAlert>

    <ModelsSetupChecklist
      v-if="setupProgressReady"
      :progress="progress"
      :dismissed="dismissed"
      @navigate="onChecklistNavigate"
      @dismiss="onDismissChecklist"
    />

    <NTabs :value="activeTab" type="line" @update:value="onTabUpdate">
      <NTabPane name="providers" tab="供应商与模型">
        <ProviderModelPanel
          v-model:expanded-ids="expandedIds"
          :providers="providers"
          :models="rows"
          :loading="loading"
          :readonly="!auth.isSuperadmin"
          @create-provider="openCreateProvider"
          @edit-provider="openEditProvider"
          @delete-provider="removeProvider"
          @create-model="openCreateModel"
          @edit-model="openEditModel"
          @test-model="onTest"
          @delete-model="onDelete"
        />
      </NTabPane>
      <NTabPane name="system" tab="系统模型">
        <SystemModelCards
          v-model:selected-models="selectedModels"
          v-model:selected-fallbacks="selectedFallbacks"
          :assignments="assignments"
          :models="rows"
          :providers="providers"
          :readonly="!auth.isSuperadmin"
          @goto-providers="gotoProvidersWithSuggestedModel"
          @saved="refreshSystemModels"
        />
        <ProjectModelOverrideEditor :assignments="assignments" :models="rows" :providers="providers" />
      </NTabPane>
    </NTabs>

    <ModelFormDialog
      v-model:show="modelDialogShow"
      :mode="modelDialogMode"
      :model="editingModel"
      :providers="providers"
      :default-provider-id="createProviderId"
      @submit="onModelSubmit"
    />
    <ProviderFormDialog
      v-model:show="providerDialogShow"
      :mode="providerDialogMode"
      :provider="editingProvider"
      @submit="onProviderSubmit"
    />
    <ChatAliasCreateDialog v-model:show="aliasDialogShow" @submit="createChatAlias" />
  </DashboardPage>
</template>
