<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{
  username: string
  displayName?: string
  userId: string
}>()

const showName = computed(() => {
  if (props.displayName != null && props.displayName !== '') {
    return props.displayName
  }
  return props.username || '—'
})

const showUsernameSub = computed(() => {
  if (props.username === '') {
    return false
  }
  return props.username !== showName.value
})

const initial = computed(() => {
  const name = showName.value
  if (name === '' || name === '—') {
    return '?'
  }
  return name.slice(0, 1).toUpperCase()
})
</script>

<template>
  <div class="user-meta">
    <span class="user-avatar" aria-hidden="true">{{ initial }}</span>
    <span class="user-meta-text">
      <span class="user-name">{{ showName }}</span>
      <span v-if="showUsernameSub" class="user-sub">@{{ username }}</span>
      <span class="user-id">ID {{ userId }}</span>
    </span>
  </div>
</template>

<style scoped>
.user-meta {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
  max-width: 100%;
}
.user-avatar {
  width: 40px;
  height: 40px;
  /* 特殊圆角豁免：圆形头像/指示点 */
  border-radius: 50%;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 15px;
  font-weight: 700;
  line-height: 1;
  color: #fff;
  background: var(--vc-accent, #ef7f1e);
}
.user-meta-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.user-name {
  font-size: 14px;
  font-weight: 650;
  line-height: 1.3;
  color: var(--vc-text-strong, #333);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.user-sub {
  font-size: 12px;
  line-height: 1.3;
  color: var(--vc-text, #43485b);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.user-id {
  font-size: 11px;
  line-height: 1.3;
  color: var(--vc-muted, #747480);
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
