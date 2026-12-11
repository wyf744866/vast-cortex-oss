<script setup lang="ts">
import type { ModelsSetupProgress } from '@/utils/modelsSetupProgress'
import { NButton, NProgress } from 'naive-ui'
import { computed } from 'vue'

const props = defineProps<{
  progress: ModelsSetupProgress
  dismissed: boolean
}>()

const emit = defineEmits<{
  navigate: [stepId: 'provider' | 'chat-model' | 'system-chat']
  dismiss: []
}>()

const show = computed(() => {
  if (!props.progress.allDone) {
    return true
  }
  return !props.dismissed
})

const progressPercentage = computed(() => {
  if (props.progress.totalCount === 0) {
    return 0
  }
  return Math.round((props.progress.completedCount / props.progress.totalCount) * 100)
})
</script>

<template>
  <section v-if="show" class="setup">
    <template v-if="!progress.allDone">
      <div class="setup-head">
        <span class="setup-title">完成模型配置</span>
        <span class="setup-count">{{ progress.completedCount }}/{{ progress.totalCount }}</span>
      </div>
      <NProgress
        type="line"
        :percentage="progressPercentage"
        :show-indicator="false"
        status="success"
      />
      <ol class="setup-steps">
        <li v-for="step in progress.steps" :key="step.id" class="setup-step">
          <button
            type="button"
            class="setup-step-btn"
            :class="{ done: step.done }"
            @click="emit('navigate', step.id)"
          >
            <span class="mark">{{ step.done ? '✓' : '○' }}</span>
            {{ step.label }}
          </button>
        </li>
      </ol>
    </template>
    <template v-else>
      <div class="setup-ready">
        <span class="ready-label">模型配置已就绪</span>
        <NButton size="tiny" quaternary @click="emit('dismiss')">不再显示</NButton>
      </div>
    </template>
  </section>
</template>

<style scoped>
.setup {
  background: #fff;
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-card);
  padding: 14px 18px 16px;
  box-shadow: 0 1px 2px rgba(67, 72, 91, 0.03);
}

.setup-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}

.setup-title {
  font-size: 13px;
  font-weight: 650;
  line-height: 22px;
  color: var(--vc-text-strong);
}

.setup-count {
  font-size: 12px;
  font-weight: 600;
  color: #8b909a;
}

.setup-steps {
  list-style: none;
  margin: 12px 0 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.setup-step-btn {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 8px 10px;
  border: none;
  border-radius: var(--vc-radius-control);
  background: transparent;
  font-size: 13px;
  line-height: 20px;
  color: var(--vc-text);
  text-align: left;
  cursor: pointer;
  transition: background 0.15s ease;
}

.setup-step-btn:hover {
  background: #f4f5f7;
}

.setup-step-btn.done {
  color: #8b909a;
}

.mark {
  flex-shrink: 0;
  width: 16px;
  font-size: 13px;
  text-align: center;
  color: #52a068;
}

.setup-step-btn:not(.done) .mark {
  color: #b0b4bc;
}

.setup-ready {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.ready-label {
  font-size: 13px;
  font-weight: 650;
  line-height: 22px;
  color: var(--vc-text-strong);
}
</style>
