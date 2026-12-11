<script setup lang="ts">
defineProps<{
  title: string
  description?: string
}>()
</script>

<template>
  <div class="dash-page">
    <header class="dash-head">
      <div class="dash-head-text">
        <h1 class="dash-title">{{ title }}</h1>
        <p v-if="description" class="dash-desc">{{ description }}</p>
      </div>
      <div v-if="$slots.actions" class="dash-actions">
        <slot name="actions" />
      </div>
    </header>
    <div class="dash-body">
      <slot />
    </div>
  </div>
</template>

<style scoped>
.dash-page {
  width: min(var(--vc-page-max-width), 100%);
  margin: 0 auto;
}
.dash-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 20px;
}
.dash-title {
  margin: 0;
  font-size: 28px;
  font-weight: 650;
  letter-spacing: -0.02em;
  color: var(--vc-text-strong);
}
.dash-desc {
  margin: 6px 0 0;
  font-size: 14px;
  line-height: 1.5;
  color: #8b909a;
  max-width: 720px;
}
.dash-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  flex-shrink: 0;
}
.dash-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
</style>
