<template>
  <div class="phone-sms-page">
    <div class="toolbar">
      <div>
        <h2>接码管理</h2>
        <p>d1jiema 手机号、卡密链接与接码任务</p>
      </div>
      <el-button type="primary" @click="loadAll">刷新</el-button>
    </div>

    <div class="stats-grid">
      <div v-for="item in statItems" :key="item.key" class="stat-item">
        <span>{{ item.label }}</span>
        <strong>{{ stats[item.key] || 0 }}</strong>
      </div>
    </div>

    <section class="section">
      <div class="section-title">
        <h3>d1jiema Token</h3>
        <div class="token-status" :class="{ configured: settings.configured, warning: settings.warning }">
          <span class="status-dot"></span>
          <span>{{ settings.configured ? '已配置' : '未配置' }}</span>
          <code v-if="settings.configured && settings.maskedToken">{{ settings.maskedToken }}</code>
          <span v-if="settings.warning" class="token-warning">{{ settings.warning }}</span>
        </div>
      </div>
      <div class="inline-form">
        <el-input v-model="tokenInput" type="password" show-password placeholder="输入新的 d1jiema Token" />
        <el-button type="primary" @click="saveToken">保存</el-button>
      </div>
    </section>

    <section class="section">
      <div class="section-title">
        <h3>导入手机号</h3>
        <span>每行：手机号 keyword 备注；短信签名不确定时 keyword 可留空</span>
      </div>
      <el-input
        v-model="importText"
        type="textarea"
        :rows="5"
        placeholder="13800138000 优酷 30天会员&#10;13800138001,,不确定短信签名"
      />
      <div class="actions">
        <el-button type="primary" @click="importPhones">导入</el-button>
      </div>
    </section>

    <section class="section">
      <div class="section-title">
        <h3>号码库</h3>
        <div class="phone-tools">
          <div class="membership-control">
            <label for="membership-days">会员天数</label>
            <el-input-number
              id="membership-days"
              v-model="membershipDays"
              :min="0"
              :max="3650"
              controls-position="right"
            />
            <span>生成卡密时使用，0 表示不显示倒计时</span>
          </div>
          <el-button type="danger" plain @click="cleanupConsumedPhones">清理已用完号码</el-button>
        </div>
      </div>
      <el-table :data="phones" border>
        <el-table-column prop="phone" label="手机号" min-width="130" />
        <el-table-column label="Keyword" min-width="120">
          <template #default="{ row }">
            {{ row.keyword || '未设置' }}
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" min-width="100" />
        <el-table-column label="冷却截止/剩余" min-width="180">
          <template #default="{ row }">
            <span v-if="row.status === 'cooldown'" class="cooldown-cell">
              {{ formatCooldown(row) }}
            </span>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column prop="reuse_count" label="复用" width="80" />
        <el-table-column prop="notes" label="备注" min-width="160" />
        <el-table-column label="操作" width="380">
          <template #default="{ row }">
            <el-button size="small" :disabled="!canGenerate(row)" @click="generate(row)">生成</el-button>
            <el-button size="small" @click="testProvider(row)">测试接口</el-button>
            <el-button v-if="row.status === 'cooldown'" size="small" type="warning" @click="clearCooldown(row)">解除冷却</el-button>
            <el-button size="small" type="danger" plain :disabled="!canDeletePhone(row)" @click="deletePhone(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </section>

    <section class="section" v-if="lastGenerated">
      <div class="section-title">
        <h3>本次生成</h3>
        <el-button size="small" @click="copy(lastGeneratedSmsUrl)">复制链接</el-button>
      </div>
      <div class="generated-box">
        <p><b>卡密：</b>{{ lastGenerated.cardKey }}</p>
        <p><b>链接：</b>{{ lastGeneratedSmsUrl }}</p>
        <p><b>会员天数：</b>{{ formatMembershipDays(lastGenerated.membershipDays) }}</p>
      </div>
    </section>

    <section class="section">
      <div class="section-title">
        <h3>卡密绑定</h3>
      </div>
      <el-table :data="bindings" border>
        <el-table-column prop="phone" label="手机号" min-width="130" />
        <el-table-column prop="status" label="状态" min-width="100" />
        <el-table-column label="成功次数" min-width="90">
          <template #default="{ row }">
            {{ formatReceiveCount(row) }}
          </template>
        </el-table-column>
        <el-table-column label="会员天数" min-width="100">
          <template #default="{ row }">
            {{ formatMembershipDays(row.membershipDays) }}
          </template>
        </el-table-column>
        <el-table-column prop="tokenSuffix" label="Token尾号" min-width="110" />
        <el-table-column prop="expiresAt" label="过期时间" min-width="170" />
        <el-table-column label="操作" width="180">
          <template #default="{ row }">
            <el-button v-if="row.status === 'pending'" size="small" type="danger" @click="revoke(row)">撤销</el-button>
            <el-button v-if="canDeleteBinding(row)" size="small" type="danger" plain @click="deleteBinding(row)">删除</el-button>
            <span v-if="row.status !== 'pending' && !canDeleteBinding(row)" class="disabled-action">-</span>
          </template>
        </el-table-column>
      </el-table>
    </section>

    <section class="section">
      <div class="section-title">
        <h3>最近任务</h3>
      </div>
      <el-table :data="attempts" border>
        <el-table-column prop="id" label="ID" width="80" />
        <el-table-column prop="phone" label="手机号" min-width="130" />
        <el-table-column prop="status" label="状态" min-width="100" />
        <el-table-column prop="pollCount" label="轮询" width="80" />
        <el-table-column prop="errorMsg" label="错误" min-width="220" />
        <el-table-column prop="releaseResult" label="Release" min-width="180" />
        <el-table-column label="日志" width="100">
          <template #default="{ row }">
            <el-button size="small" @click="showAttemptEvents(row)">查看</el-button>
          </template>
        </el-table-column>
      </el-table>
    </section>

    <el-dialog v-model="eventDialogVisible" title="接码日志" width="760px">
      <div v-if="selectedAttempt" class="diagnostic-summary">
        <span>任务 ID：{{ selectedAttempt.id }}</span>
        <span>手机号：{{ selectedAttempt.phone }}</span>
        <span>Keyword：{{ selectedAttempt.keyword || '未设置' }}</span>
        <span>轮询：{{ selectedAttempt.pollCount || 0 }}</span>
      </div>
      <el-table :data="attemptEvents" border v-loading="eventLoading">
        <el-table-column prop="eventType" label="事件" width="120" />
        <el-table-column prop="createdAt" label="时间" width="180" />
        <el-table-column label="d1jiema 原始返回" min-width="360">
          <template #default="{ row }">
            <pre class="raw-response">{{ row.rawResponse || '-' }}</pre>
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>

    <el-dialog v-model="testDialogVisible" title="d1jiema 接口测试结果" width="760px">
      <div v-if="testResult" class="test-result">
        <p><b>手机号：</b>{{ testResult.phone }}</p>
        <p><b>Keyword：</b>{{ testResult.keyword || '未设置，本次未传 keyWord' }}</p>
        <p><b>getPhone：</b><el-tag size="small">{{ testResult.getPhoneType }}</el-tag></p>
        <pre class="raw-response">{{ testResult.getPhoneRaw || '-' }}</pre>
        <template v-if="!testResult.getMsgSkipped">
          <p><b>getMsg：</b><el-tag size="small">{{ testResult.getMsgType }}</el-tag></p>
          <pre class="raw-response">{{ testResult.getMsgRaw || '-' }}</pre>
        </template>
        <template v-if="!testResult.releaseSkipped">
          <p><b>release：</b><el-tag size="small">{{ testResult.releaseType }}</el-tag></p>
          <pre class="raw-response">{{ testResult.releaseRaw || '-' }}</pre>
        </template>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { phoneSmsApi } from '../services/api.js'

const phones = ref([])
const bindings = ref([])
const attempts = ref([])
const stats = ref({})
const settings = ref({ configured: false, maskedToken: '', warning: '' })
const tokenInput = ref('')
const importText = ref('')
const membershipDays = ref(30)
const lastGenerated = ref(null)
const eventDialogVisible = ref(false)
const eventLoading = ref(false)
const selectedAttempt = ref(null)
const attemptEvents = ref([])
const testDialogVisible = ref(false)
const testResult = ref(null)
const nowTick = ref(Date.now())
let clockTimer = null
const SMS_BASE_URL = 'http://8.137.153.77'

const statItems = computed(() => [
  { key: 'totalPhones', label: '号码总数' },
  { key: 'availablePhones', label: '可用号码' },
  { key: 'receivingPhones', label: '接码中' },
  { key: 'usedLinks', label: '已使用链接' },
  { key: 'timeoutLinks', label: '超时链接' },
  { key: 'reuseCount', label: '复用次数' }
])

const toSmsUrl = (pathOrUrl) => {
  if (!pathOrUrl) return ''
  if (/^https?:\/\//i.test(pathOrUrl)) return pathOrUrl
  const path = pathOrUrl.startsWith('/') ? pathOrUrl : `/${pathOrUrl}`
  return `${SMS_BASE_URL}${path}`
}

const lastGeneratedSmsUrl = computed(() => toSmsUrl(lastGenerated.value?.smsPath))

const loadAll = async () => {
  await Promise.all([loadPhones(), loadBindings(), loadAttempts(), loadStats(), loadSettings()])
}

const loadPhones = async () => {
  const res = await phoneSmsApi.getPhones()
  if (res.success) phones.value = res.data || []
}

const loadBindings = async () => {
  const res = await phoneSmsApi.getBindings()
  if (!res.success) return
  // 后端改为分页返回 { items, total, limit, offset }，兼容旧数组格式
  const data = res.data
  if (Array.isArray(data)) {
    bindings.value = activeBindings(data)
  } else if (data && Array.isArray(data.items)) {
    bindings.value = activeBindings(data.items)
  } else {
    bindings.value = []
  }
}

const loadAttempts = async () => {
  const res = await phoneSmsApi.getAttempts()
  if (res.success) attempts.value = res.data || []
}

const loadStats = async () => {
  const res = await phoneSmsApi.getStats()
  if (res.success) stats.value = res.data || {}
}

const loadSettings = async () => {
  const res = await phoneSmsApi.getSettings()
  if (res.success) settings.value = res.data || settings.value
}

const saveToken = async () => {
  const res = await phoneSmsApi.saveToken(tokenInput.value)
  if (res.success) {
    ElMessage.success(res.message || '已保存')
    tokenInput.value = ''
    await loadSettings()
  } else {
    ElMessage.error(res.message || '保存失败')
  }
}

const importPhones = async () => {
  const res = await phoneSmsApi.importPhones(importText.value)
  if (res.success) {
    ElMessage.success('导入成功')
    importText.value = ''
    await loadAll()
  } else {
    ElMessage.error(res.message || '导入失败')
  }
}

const generate = async (row) => {
  const res = await phoneSmsApi.generateBinding(row.id, membershipDays.value)
  if (res.success) {
    lastGenerated.value = res.data
    ElMessage.success('生成成功')
    await loadAll()
  } else {
    ElMessage.error(res.message || '生成失败')
  }
}

const clearCooldown = async (row) => {
  const res = await phoneSmsApi.clearCooldown(row.id)
  if (res.success) {
    ElMessage.success('已解除冷却')
    await loadAll()
  } else {
    ElMessage.error(res.message || '解除冷却失败')
  }
}

const deletePhone = async (row) => {
  await ElMessageBox.confirm(
    `确认删除手机号 ${row.phone}？该操作会同时清理关联的接码绑定、接码任务和任务日志，删除后不可恢复。`,
    '确认删除手机号',
    {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消'
    }
  )
  const res = await phoneSmsApi.deletePhone(row.id)
  if (res.success) {
    ElMessage.success(res.message || '已删除')
    await loadAll()
  } else {
    ElMessage.error(res.message || '删除失败')
  }
}

const cleanupConsumedPhones = async () => {
  await ElMessageBox.confirm(
    '确认清理所有状态为 consumed 的已用完号码？该操作会同时清理关联的接码绑定、接码任务和任务日志，删除后不可恢复。',
    '清理已用完号码',
    {
      type: 'warning',
      confirmButtonText: '确认清理',
      cancelButtonText: '取消'
    }
  )
  const res = await phoneSmsApi.cleanupConsumedPhones()
  if (res.success) {
    ElMessage.success(res.message || '清理完成')
    await loadAll()
  } else {
    ElMessage.error(res.message || '清理失败')
  }
}

const revoke = async (row) => {
  await ElMessageBox.confirm('撤销后该号码可重新生成新链接，旧链接永久失效。', '确认撤销', {
    type: 'warning'
  })
  const res = await phoneSmsApi.revokeBinding(row.id)
  if (res.success) {
    ElMessage.success('已撤销')
    if (lastGenerated.value && lastGenerated.value.bindingId === row.id) {
      lastGenerated.value = null
    }
    await loadAll()
  } else {
    ElMessage.error(res.message || '撤销失败')
  }
}

const deleteBinding = async (row) => {
  await ElMessageBox.confirm(
    `确认删除手机号 ${row.phone} 的这条绑定记录？该操作会同时清理关联的接码任务和任务日志，删除后不可恢复。`,
    '确认删除绑定记录',
    {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消'
    }
  )
  const res = await phoneSmsApi.deleteBinding(row.id)
  if (res.success) {
    ElMessage.success(res.message || '已删除')
    await Promise.all([loadBindings(), loadAttempts(), loadStats()])
  } else {
    ElMessage.error(res.message || '删除失败')
  }
}

const testProvider = async (row) => {
  try {
    const { value } = await ElMessageBox.prompt(
      'Keyword 必须匹配短信签名，例如短信里【腾讯】才填腾讯；不确定可以留空测试。',
      '测试 d1jiema 接口',
      {
        confirmButtonText: '开始测试',
        cancelButtonText: '取消',
        inputValue: row.keyword || '',
        inputPlaceholder: '留空表示不传 keyWord'
      }
    )
    const res = await phoneSmsApi.testProvider(row.id, value || '')
    if (res.success) {
      testResult.value = res.data
      testDialogVisible.value = true
      ElMessage.success('测试完成')
    } else {
      ElMessage.error(res.message || '测试失败')
    }
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') {
      ElMessage.error(error?.message || '测试取消或失败')
    }
  }
}

const showAttemptEvents = async (row) => {
  selectedAttempt.value = row
  attemptEvents.value = []
  eventDialogVisible.value = true
  eventLoading.value = true
  try {
    const res = await phoneSmsApi.getAttemptEvents(row.id)
    if (res.success) {
      attemptEvents.value = res.data || []
    } else {
      ElMessage.error(res.message || '接码日志查询失败')
    }
  } finally {
    eventLoading.value = false
  }
}

const copy = async (text) => {
  if (!text) {
    ElMessage.warning('暂无可复制内容')
    return
  }

  try {
    if (navigator.clipboard && window.isSecureContext) {
      await navigator.clipboard.writeText(text)
    } else {
      const textarea = document.createElement('textarea')
      textarea.value = text
      textarea.setAttribute('readonly', '')
      textarea.style.position = 'fixed'
      textarea.style.left = '-9999px'
      document.body.appendChild(textarea)
      textarea.select()
      const ok = document.execCommand('copy')
      document.body.removeChild(textarea)
      if (!ok) throw new Error('copy command failed')
    }
    ElMessage.success('已复制')
  } catch (error) {
    ElMessage.error('复制失败，请手动复制')
  }
}

const canGenerate = (row) => row.status === 'available' || (row.status === 'cooldown' && !isCooldownActive(row))

const canDeletePhone = (row) => ['consumed', 'available', 'cooldown'].includes(row.status)

const activeBindings = (items) => items.filter(item => item.status !== 'revoked')

const canDeleteBinding = (row) => {
  if (!row || !row.status) return false
  if (['error', 'timeout', 'expired', 'revoked'].includes(row.status)) return true
  const success = Number(row.successCount || 0)
  const max = Math.max(1, Number(row.maxSuccessCount || 2))
  return row.status === 'used' && success >= max
}

const formatMembershipDays = (days) => {
  const value = Number(days || 0)
  return value > 0 ? `${value}天` : '-'
}

const formatReceiveCount = (row) => {
  const success = Number(row.successCount || 0)
  const max = Number(row.maxSuccessCount || 2)
  return `${success}/${max}`
}

const cooldownTimestamp = (row) => {
  const value = row.cooldown_until || row.cooldownUntil
  if (!value) return 0
  const ts = new Date(value).getTime()
  return Number.isFinite(ts) ? ts : 0
}

const isCooldownActive = (row) => {
  const ts = cooldownTimestamp(row)
  return ts > nowTick.value
}

const formatCooldown = (row) => {
  const ts = cooldownTimestamp(row)
  if (!ts) return '无截止时间'
  const dateText = new Date(ts).toLocaleString()
  const remaining = Math.ceil((ts - nowTick.value) / 60000)
  return remaining > 0 ? `${dateText}，剩余约 ${remaining} 分钟` : `${dateText}，已到期，刷新后恢复`
}

onMounted(() => {
  loadAll()
  clockTimer = setInterval(() => {
    nowTick.value = Date.now()
  }, 30000)
})

onUnmounted(() => {
  clearInterval(clockTimer)
})
</script>

<style scoped>
.phone-sms-page {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.toolbar,
.section {
  background: #ffffff;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  padding: 18px;
}

.toolbar,
.section-title,
.inline-form,
.actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
}

.toolbar h2,
.section-title h3 {
  margin: 0;
  color: #111827;
}

.toolbar p,
.section-title span {
  margin: 4px 0 0;
  color: #6b7280;
  font-size: 13px;
}

.token-status {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-height: 28px;
  padding: 4px 10px;
  border: 1px solid #e5e7eb;
  border-radius: 6px;
  background: #f9fafb;
  color: #6b7280;
  font-size: 13px;
  white-space: nowrap;
}

.token-status.configured {
  border-color: #bbf7d0;
  background: #f0fdf4;
  color: #166534;
}

.token-status.warning {
  border-color: #fde68a;
  background: #fffbeb;
  color: #92400e;
}

.token-status span {
  margin: 0;
  color: inherit;
  font-size: 13px;
}

.status-dot {
  width: 8px;
  height: 8px;
  margin: 0;
  border-radius: 50%;
  background: #9ca3af;
}

.token-status.configured .status-dot {
  background: #22c55e;
}

.token-status.warning .status-dot {
  background: #f59e0b;
}

.token-status code {
  color: inherit;
  font-family: inherit;
  font-size: 13px;
}

.token-warning {
  max-width: 420px;
  overflow: hidden;
  text-overflow: ellipsis;
}

.stats-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(140px, 1fr));
  gap: 12px;
}

.stat-item {
  background: #ffffff;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  padding: 16px;
}

.stat-item span {
  display: block;
  color: #6b7280;
  font-size: 13px;
}

.stat-item strong {
  display: block;
  color: #111827;
  font-size: 26px;
  margin-top: 8px;
}

.inline-form {
  margin-top: 14px;
}

.membership-control {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  justify-content: flex-end;
}

.phone-tools {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  justify-content: flex-end;
}

.membership-control label {
  color: #374151;
  font-size: 14px;
  font-weight: 600;
}

.membership-control span {
  margin: 0;
  color: #6b7280;
  font-size: 13px;
}

.actions {
  justify-content: flex-end;
  margin-top: 12px;
}

.generated-box {
  background: #f9fafb;
  border: 1px solid #e5e7eb;
  border-radius: 6px;
  padding: 12px;
  word-break: break-all;
}

.diagnostic-summary {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 18px;
  margin-bottom: 12px;
  color: #374151;
  font-size: 13px;
}

.raw-response {
  margin: 0;
  white-space: pre-wrap;
  word-break: break-word;
  color: #111827;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 12px;
  line-height: 1.5;
}

.test-result p {
  margin: 10px 0 6px;
}

.cooldown-cell {
  color: #b45309;
  font-size: 13px;
}

.disabled-action {
  color: #9ca3af;
  font-size: 13px;
}

@media (max-width: 768px) {
  .toolbar,
  .section-title,
  .inline-form,
  .phone-tools {
    align-items: stretch;
    flex-direction: column;
  }
}
</style>
