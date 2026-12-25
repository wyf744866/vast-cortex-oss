<script setup lang="ts">
import {
  getAgentSandboxStatus,
  type AgentSandboxStatus,
} from '@/api/agentDefinitions'
import {
  defaultSandboxForm,
  type AgentSandboxForm,
} from '@/utils/agentSandboxConfig'
import { NSelect, type SelectOption } from 'naive-ui'
import { computed, onMounted, ref, watch } from 'vue'

const SANDBOX_MODE_LOCAL = 'LOCAL'
const SANDBOX_MODE_DOCKER = 'DOCKER'
const ISOLATION_USER = 'USER'
const ISOLATION_SESSION = 'SESSION'
const IMAGE_DEFAULT_VALUE = ''

const props = defineProps<{
  disabled?: boolean
  shellEnabled: boolean
}>()

const form = defineModel<AgentSandboxForm>({ required: true })

const status = ref<AgentSandboxStatus | null>(null)
const statusError = ref('')

const modeOptions: SelectOption[] = [
  { label: '本地目录', value: SANDBOX_MODE_LOCAL },
  { label: 'Docker 沙盒', value: SANDBOX_MODE_DOCKER },
]

const isolationOptions: SelectOption[] = [
  { label: '按用户', value: ISOLATION_USER },
  { label: '按会话', value: ISOLATION_SESSION },
]

const imageOptions = computed<SelectOption[]>(() => {
  const options: SelectOption[] = [
    { label: '使用站点默认镜像', value: IMAGE_DEFAULT_VALUE },
  ]
  const allowed = status.value?.allowedImages ?? []
  for (const item of allowed) {
    const readyLabel = item.ready ? '本机已就绪' : '未导入'
    options.push({
      label: `${item.image}（${readyLabel}）`,
      value: item.image,
    })
  }
  return options
})

const selectedImageReady = computed(() => {
  if (form.value.mode !== SANDBOX_MODE_DOCKER) {
    return true
  }
  const current = status.value
  if (current == null) {
    return false
  }
  const image = form.value.image.trim() === '' ? current.defaultImage : form.value.image.trim()
  for (const item of current.allowedImages) {
    if (item.image === image) {
      return item.ready
    }
  }
  return current.defaultImage === image && current.defaultImageReady
})

const showLocalShellWarning = computed(() => {
  return props.shellEnabled && form.value.mode === SANDBOX_MODE_LOCAL
})

const showOfflineLoadHint = computed(() => {
  if (status.value == null) {
    return false
  }
  if (!status.value.enabled) {
    return true
  }
  if (form.value.mode === SANDBOX_MODE_DOCKER && !selectedImageReady.value) {
    return true
  }
  return false
})

async function loadStatus(): Promise<void> {
  statusError.value = ''
  try {
    status.value = await getAgentSandboxStatus()
  } catch (err) {
    status.value = null
    statusError.value = err instanceof Error ? err.message : '无法读取沙盒状态'
  }
}

function validateBeforeSave(): string | null {
  if (
    status.value?.requireSandboxForShell === true &&
    props.shellEnabled &&
    form.value.mode !== SANDBOX_MODE_DOCKER
  ) {
    form.value = { ...form.value, mode: SANDBOX_MODE_DOCKER }
    return '站点要求开启 Shell 时必须使用 Docker 沙盒'
  }
  return null
}

onMounted(() => {
  if (form.value == null) {
    form.value = defaultSandboxForm()
  }
  void loadStatus()
})

watch(
  () => props.shellEnabled,
  (enabled) => {
    if (
      enabled &&
      status.value?.requireSandboxForShell === true &&
      form.value.mode !== SANDBOX_MODE_DOCKER
    ) {
      form.value = { ...form.value, mode: SANDBOX_MODE_DOCKER }
    }
  },
)

defineExpose({
  validateBeforeSave,
  loadStatus,
})
</script>

<template>
  <div class="sandbox-block">
    <div class="sandbox-title">沙盒隔离</div>
    <p class="section-note">
      本地目录在 VastCortex 进程所在主机执行文件与命令；Docker 沙盒在隔离容器中运行。
    </p>
    <div v-if="status != null" class="sandbox-status">
      <span>站点{{ status.enabled ? '已启用' : '未启用' }}沙盒</span>
      <span>Docker {{ status.dockerReachable ? '已连通' : '不可达' }}</span>
      <span>默认镜像{{ status.defaultImageReady ? '已就绪' : '未导入' }}</span>
    </div>
    <p v-else-if="statusError !== ''" class="sandbox-warn">{{ statusError }}</p>
    <div class="sandbox-fields">
      <label class="sandbox-field">
        <span>运行模式</span>
        <NSelect
          v-model:value="form.mode"
          :options="modeOptions"
          :disabled="disabled"
        />
      </label>
      <label class="sandbox-field">
        <span>镜像</span>
        <NSelect
          v-model:value="form.image"
          :options="imageOptions"
          :disabled="disabled || form.mode !== SANDBOX_MODE_DOCKER"
        />
      </label>
      <label class="sandbox-field">
        <span>隔离粒度</span>
        <NSelect
          v-model:value="form.isolationScope"
          :options="isolationOptions"
          :disabled="disabled"
        />
      </label>
    </div>
    <p class="section-note">对外 / Public 调用固定按会话隔离，不受此处「按用户」影响。</p>
    <p v-if="showLocalShellWarning && status?.requireSandboxForShell !== true" class="sandbox-warn">
      已允许 Shell 执行，但当前仍使用本地目录。命令会作用在宿主机上，生产环境建议改用 Docker 沙盒。
    </p>
    <p v-if="showLocalShellWarning && status?.requireSandboxForShell === true" class="sandbox-warn">
      站点已要求 Shell 必须走 Docker 沙盒，保存前请将运行模式切换为 Docker 沙盒。
    </p>
    <p v-if="showOfflineLoadHint" class="section-note">
      站点未开启或目标镜像未导入时，请在目标机执行
      <code>docker/sandbox/load-image.sh</code>
      导入离线镜像包。控制台不提供在线拉取。
    </p>
  </div>
</template>

<style scoped>
.sandbox-block {
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-card);
  background: #fff;
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.sandbox-title {
  font-size: 13px;
  font-weight: 650;
  color: var(--vc-text-strong);
}
.sandbox-status {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 12px;
  color: #4b5563;
}
.sandbox-fields {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
  gap: 10px;
}
.sandbox-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 12px;
  color: #4b5563;
}
.sandbox-warn {
  margin: 0;
  padding: 8px 10px;
  border-radius: var(--vc-radius-control);
  background: rgba(217, 119, 6, 0.12);
  color: #b45309;
  font-size: 12px;
  line-height: 1.6;
}
.section-note {
  margin: 0;
  font-size: 12px;
  line-height: 1.6;
  color: #6b7280;
}
</style>
