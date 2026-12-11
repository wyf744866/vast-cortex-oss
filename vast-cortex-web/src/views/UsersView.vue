<script setup lang="ts">
import {
  createUser,
  deleteUser,
  listUsers,
  resetUserPassword,
  updateUser,
  type AdminUserItem,
} from '@/api/users'
import UserMetaCell from '@/components/UserMetaCell.vue'
import { useAuthStore } from '@/stores/auth'
import { Plus } from '@vicons/tabler'
import {
  NButton, NIcon,
  NDataTable,
  NForm,
  NFormItem,
  NInput,
  NModal,
  NSelect,
  NTooltip,
  useDialog,
  useMessage,
  type DataTableColumns,
  type SelectOption,
} from 'naive-ui'
import { computed, h, onMounted, ref, type VNode } from 'vue'

const message = useMessage()
const dialog = useDialog()
const auth = useAuthStore()

const items = ref<AdminUserItem[]>([])
const loading = ref(false)
const refreshing = ref(false)
const total = ref(0)
const searchKeyword = ref('')
const roleFilter = ref<string | null>(null)

const createOpen = ref(false)
const creating = ref(false)
const createUsername = ref('')
const createDisplayName = ref('')
const createRole = ref('user')
const createPassword = ref('')

const editOpen = ref(false)
const editing = ref(false)
const editTarget = ref<AdminUserItem | null>(null)
const editDisplayName = ref('')
const editRole = ref('user')
const editStatus = ref('active')
/** 留空表示不改密码 */
const editPassword = ref('')

const statusOptions: SelectOption[] = [
  { label: '正常', value: 'active' },
  { label: '已禁用', value: 'disabled' },
]

function svgRoot(children: VNode[]): VNode {
  return h(
    'svg',
    {
      xmlns: 'http://www.w3.org/2000/svg',
      width: '14',
      height: '14',
      viewBox: '0 0 24 24',
      fill: 'none',
      stroke: 'currentColor',
      'stroke-width': '2',
      'stroke-linecap': 'round',
      'stroke-linejoin': 'round',
      'aria-hidden': 'true',
    },
    children,
  )
}

/** lucide square-pen */
function editIcon(): VNode {
  return svgRoot([
    h('path', { d: 'M12 3H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-7' }),
    h('path', { d: 'M18.375 2.625a2.121 2.121 0 1 1 3 3L12 15l-4 1 1-4Z' }),
  ])
}

/** lucide trash-2 */
function trashIcon(): VNode {
  return svgRoot([
    h('path', { d: 'M3 6h18' }),
    h('path', { d: 'M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6' }),
    h('path', { d: 'M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2' }),
    h('line', { x1: '10', x2: '10', y1: '11', y2: '17' }),
    h('line', { x1: '14', x2: '14', y1: '11', y2: '17' }),
  ])
}

const roleOptions = computed<SelectOption[]>(() => {
  if (auth.isSuperadmin) {
    return [
      { label: '普通用户', value: 'user' },
      { label: '管理员', value: 'admin' },
      { label: '超级管理员', value: 'superadmin' },
    ]
  }
  return [{ label: '普通用户', value: 'user' }]
})

const filterRoleOptions = computed<SelectOption[]>(() => [
  { label: '全部角色', value: '' },
  { label: '普通用户', value: 'user' },
  { label: '管理员', value: 'admin' },
  { label: '超级管理员', value: 'superadmin' },
])

const filteredItems = computed(() => {
  const keyword = searchKeyword.value.trim().toLowerCase()
  return items.value.filter((user) => {
    const matchesKeyword =
      keyword === ''
      || [user.username, user.displayName, user.id].some((value) =>
        String(value || '').toLowerCase().includes(keyword),
      )
    const matchesRole = roleFilter.value == null || roleFilter.value === '' || user.role === roleFilter.value
    return matchesKeyword && matchesRole
  })
})

function roleLabel(role: string): string {
  if (role === 'superadmin') {
    return '超级管理员'
  }
  if (role === 'admin') {
    return '管理员'
  }
  if (role === 'user') {
    return '普通用户'
  }
  return role
}

function formatLastLogin(value: string | null | undefined): string {
  if (value == null || value === '') {
    return '—'
  }
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) {
    return '—'
  }
  return date.toLocaleString()
}

async function refresh(): Promise<void> {
  loading.value = true
  try {
    const page = await listUsers(1, 100)
    items.value = page.items
    total.value = page.total
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载用户失败')
  } finally {
    loading.value = false
  }
}

async function handleRefresh(): Promise<void> {
  if (refreshing.value) {
    return
  }
  refreshing.value = true
  try {
    await refresh()
    message.success('刷新成功')
  } finally {
    refreshing.value = false
  }
}

function openCreate(): void {
  createUsername.value = ''
  createDisplayName.value = ''
  createRole.value = 'user'
  createPassword.value = ''
  createOpen.value = true
}

async function submitCreate(): Promise<void> {
  creating.value = true
  try {
    await createUser({
      username: createUsername.value.trim(),
      displayName: createDisplayName.value.trim() || undefined,
      role: createRole.value,
      initialPassword: createPassword.value,
    })
    message.success('用户创建成功')
    createOpen.value = false
    await refresh()
  } catch (e) {
    message.error(e instanceof Error ? e.message : '创建失败')
  } finally {
    creating.value = false
  }
}

function confirmDelete(row: AdminUserItem): void {
  if (row.id === auth.userId) {
    message.error('不能删除自己的账户')
    return
  }
  dialog.error({
    title: '确认删除用户',
    content: `确定删除用户「${row.username}」吗？删除后该用户将无法登录系统。`,
    positiveText: '删除',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        await deleteUser(row.id)
        message.success('用户已删除')
        await refresh()
      } catch (e) {
        message.error(e instanceof Error ? e.message : '删除失败')
      }
    },
  })
}

function openEdit(row: AdminUserItem): void {
  editTarget.value = row
  editDisplayName.value = row.displayName || ''
  editRole.value = String(row.role || 'user')
  editStatus.value = row.status === 'disabled' ? 'disabled' : 'active'
  editPassword.value = ''
  editOpen.value = true
}

async function submitEdit(): Promise<void> {
  if (editTarget.value == null) {
    return
  }
  editing.value = true
  try {
    const body: { displayName?: string; role?: string; status?: string } = {
      displayName: editDisplayName.value.trim(),
      status: editStatus.value,
    }
    if (auth.isSuperadmin) {
      body.role = editRole.value
    }
    await updateUser(editTarget.value.id, body)
    const newPassword = editPassword.value
    if (newPassword !== '') {
      await resetUserPassword(editTarget.value.id, newPassword)
    }
    message.success(newPassword !== '' ? '用户已更新，密码已重置' : '用户已更新')
    editOpen.value = false
    await refresh()
  } catch (e) {
    message.error(e instanceof Error ? e.message : '更新失败')
  } finally {
    editing.value = false
  }
}

function renderActionButtons(row: AdminUserItem): VNode {
  const isSelf = row.id === auth.userId
  const editBtn = h(
    NButton,
    {
      size: 'small',
      quaternary: true,
      class: 'table-icon-btn',
      title: '编辑',
      onClick: () => openEdit(row),
    },
    { icon: () => editIcon() },
  )
  const deleteBtn = h(
    NButton,
    {
      size: 'small',
      quaternary: true,
      type: 'error',
      class: 'table-icon-btn',
      title: '删除',
      disabled: isSelf,
      onClick: () => confirmDelete(row),
    },
    { icon: () => trashIcon() },
  )
  const deleteNode = isSelf
    ? h(
        NTooltip,
        { trigger: 'hover' },
        {
          trigger: () => h('span', { class: 'delete-wrap' }, [deleteBtn]),
          default: () => '不能删除自己的账户',
        },
      )
    : deleteBtn
  return h('div', { class: 'row-actions' }, [editBtn, deleteNode])
}

const columns = computed<DataTableColumns<AdminUserItem>>(() => [
  {
    title: '用户',
    key: 'user',
    minWidth: 220,
    render(row) {
      return h(UserMetaCell, {
        username: row.username,
        displayName: row.displayName,
        userId: row.id,
      })
    },
  },
  {
    title: '角色',
    key: 'role',
    width: 120,
    render(row) {
      const roleTone =
        row.role === 'superadmin'
          ? 'vc-badge-warning'
          : row.role === 'admin'
            ? 'vc-badge-info'
            : 'vc-badge-success'
      return h('span', { class: ['vc-badge', roleTone, 'role-badge', `role-${row.role}`] }, roleLabel(String(row.role)))
    },
  },
  {
    title: '状态',
    key: 'status',
    width: 96,
    render(row) {
      const active = row.status === 'active'
      return h(
        'span',
        {
          class: [
            'vc-badge',
            active ? 'vc-badge-success' : 'vc-badge-neutral',
            'status-badge',
            active ? 'is-active' : 'is-disabled',
          ],
        },
        active ? '正常' : '已禁用',
      )
    },
  },
  {
    title: '所属部门',
    key: 'departmentName',
    minWidth: 100,
    ellipsis: { tooltip: true },
    render(row) {
      return row.departmentName || '—'
    },
  },
  {
    title: '最后登录',
    key: 'lastLoginAt',
    width: 168,
    render(row) {
      return h('span', { class: 'time-text' }, formatLastLogin(row.lastLoginAt))
    },
  },
  {
    title: '操作',
    key: 'actions',
    width: 96,
    render(row) {
      return renderActionButtons(row)
    },
  },
])

onMounted(() => {
  void refresh()
})
</script>

<template>
  <div class="user-management">
    <header class="settings-header">
      <div class="settings-header-copy">
        <h2 class="settings-section-title">用户管理</h2>
        <p class="settings-section-description">
          管理系统用户，请谨慎操作。删除用户后该用户将无法登录系统。
        </p>
      </div>
      <div class="settings-header-actions">
        <NButton
          quaternary
          class="refresh-btn"
          title="刷新"
          :loading="refreshing"
          @click="handleRefresh"
        >
          刷新
        </NButton>
        <NButton type="primary" @click="openCreate"><template #icon><NIcon :component="Plus" /></template>添加用户</NButton>
      </div>
    </header>

    <div class="filter-section">
      <NInput
        v-model:value="searchKeyword"
        class="search-input"
        clearable
        placeholder="搜索用户名 / 展示名 / ID"
      />
      <div class="filter-actions">
        <NSelect
          v-model:value="roleFilter"
          class="filter-select"
          :options="filterRoleOptions"
          placeholder="全部角色"
          clearable
        />
        <span class="muted">共 {{ filteredItems.length }} / {{ total }} 人</span>
      </div>
    </div>

    <div class="table-wrap">
      <NDataTable
        :columns="columns"
        :data="filteredItems"
        :loading="loading"
        :bordered="false"
        :single-line="false"
        size="medium"
        class="users-table"
      />
    </div>

    <NModal v-model:show="createOpen" preset="card" title="添加用户" style="width: 480px">
      <NForm label-placement="top" size="medium">
        <NFormItem label="用户名" required>
          <NInput v-model:value="createUsername" placeholder="同时作为用户 id" />
        </NFormItem>
        <NFormItem label="展示名">
          <NInput v-model:value="createDisplayName" placeholder="可选，界面展示用" />
        </NFormItem>
        <NFormItem label="角色">
          <NSelect v-model:value="createRole" :options="roleOptions" />
        </NFormItem>
        <NFormItem label="初始密码" required>
          <NInput v-model:value="createPassword" type="password" show-password-on="click" />
        </NFormItem>
      </NForm>
      <template #footer>
        <NButton @click="createOpen = false">取消</NButton>
        <NButton type="primary" :loading="creating" @click="submitCreate">创建</NButton>
      </template>
    </NModal>

    <NModal v-model:show="editOpen" preset="card" title="编辑用户" style="width: 480px">
      <NForm label-placement="top" size="medium">
        <NFormItem label="用户名">
          <NInput :value="editTarget?.username ?? ''" disabled />
        </NFormItem>
        <NFormItem label="展示名">
          <NInput v-model:value="editDisplayName" placeholder="可选，界面展示用" />
        </NFormItem>
        <NFormItem v-if="auth.isSuperadmin" label="角色">
          <NSelect v-model:value="editRole" :options="roleOptions" />
        </NFormItem>
        <NFormItem v-else label="角色">
          <NInput :value="roleLabel(editRole)" disabled />
        </NFormItem>
        <NFormItem label="状态">
          <NSelect
            v-model:value="editStatus"
            :options="statusOptions"
            :disabled="editTarget?.id === auth.userId"
          />
        </NFormItem>
        <NFormItem label="重置密码">
          <NInput
            v-model:value="editPassword"
            type="password"
            show-password-on="click"
            placeholder="留空则不修改密码"
          />
        </NFormItem>
      </NForm>
      <template #footer>
        <NButton @click="editOpen = false">取消</NButton>
        <NButton type="primary" :loading="editing" @click="submitEdit">保存</NButton>
      </template>
    </NModal>
  </div>
</template>

<style scoped>
.user-management {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.settings-header {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  padding-right: 28px;
}
.settings-header-copy {
  min-width: 0;
  flex: 1;
}
.settings-section-title {
  margin: 0 0 8px;
  font-size: 16px;
  font-weight: 600;
  line-height: 1.4;
  color: var(--vc-text-strong, #333);
}
.settings-section-description {
  margin: 0;
  font-size: 13px;
  line-height: 1.5;
  color: var(--vc-muted, #747480);
}
.settings-header-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}
.refresh-btn {
  color: var(--vc-muted, #747480);
}

.filter-section {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.search-input {
  width: 280px;
  max-width: 100%;
}
.filter-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-left: auto;
}
.filter-select {
  width: 140px;
}

.table-wrap {
  border: 1px solid #e8eaed;
  border-radius: var(--vc-radius-control);
  overflow: hidden;
  background: #fff;
}
.users-table :deep(.n-data-table-th) {
  padding: 12px 16px;
  font-size: 13px;
  font-weight: 600;
  color: var(--vc-muted, #747480);
  background: #fafbfc;
}
.users-table :deep(.n-data-table-td) {
  padding: 14px 16px;
  vertical-align: middle;
}

.muted {
  color: var(--vc-muted, #747480);
  font-size: 13px;
}

@media (max-width: 720px) {
  .settings-header {
    flex-direction: column;
    align-items: stretch;
    padding-right: 0;
  }
  .filter-section {
    align-items: stretch;
  }
  .search-input,
  .filter-actions {
    width: 100%;
  }
  .filter-actions {
    margin-left: 0;
  }
  .filter-select {
    flex: 1;
  }
}
</style>

<!-- render(h) 节点吃不到 scoped，徽章/操作按钮样式放这里 -->
<style>
/* 角色/状态徽章视觉由全局 .vc-badge 承担 */
.users-table .row-actions {
  display: inline-flex;
  align-items: center;
  gap: 2px;
}
.users-table .table-icon-btn {
  color: var(--vc-muted, #747480);
  padding: 0 6px;
}
.users-table .table-icon-btn.n-button--error-type {
  color: #dc2626;
}
.users-table .table-icon-btn.n-button--error-type:not(.n-button--disabled):hover {
  color: #b91c1c;
}
.users-table .delete-wrap {
  display: inline-flex;
}
.users-table .time-text {
  font-size: 13px;
  color: var(--vc-muted, #747480);
  white-space: nowrap;
}
</style>
