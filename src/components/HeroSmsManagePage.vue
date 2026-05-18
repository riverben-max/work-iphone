<template>
  <div class="hero-sms-page">
    <div class="toolbar">
      <div>
        <h2>HeroSMS 接码管理</h2>
        <p>独立 HeroSMS 7 天租用接码任务，不使用 d1 手机号库。</p>
      </div>
      <div class="toolbar-actions">
        <el-button @click="$emit('back')">返回平台选择</el-button>
        <el-button type="primary" @click="loadAll">刷新</el-button>
      </div>
    </div>

    <div class="stats-grid">
      <div v-for="item in statItems" :key="item.key" class="stat-item">
        <span>{{ item.label }}</span>
        <strong>{{ formatStat(stats[item.key], item.key) }}</strong>
      </div>
    </div>

    <section class="section">
      <div class="section-title">
        <h3>HeroSMS 设置</h3>
        <div class="token-status" :class="{ configured: settings.configured, warning: settings.warning }">
          <span class="status-dot"></span>
          <span>{{ settings.configured ? '已配置' : '未配置' }}</span>
          <code v-if="settings.configured && settings.maskedApiKey">{{ settings.maskedApiKey }}</code>
          <span v-if="settings.balance || settings.balanceRaw" class="balance">{{ settings.balance ? `余额 ${settings.balance}` : settings.balanceRaw }}</span>
          <span v-if="settings.warning || settings.balanceError" class="token-warning">{{ settings.warning || settings.balanceError }}</span>
        </div>
      </div>
      <div class="form-grid">
        <el-input v-model="apiKeyInput" type="password" show-password placeholder="输入 HeroSMS API Key" />
        <el-button type="primary" @click="saveApiKey">保存 API Key</el-button>
        <el-input v-model="serviceCode" placeholder="service，例如 ot / tg / go / wa" @change="loadCountries" />
        <el-select
          v-model="countryId"
          filterable
          clearable
          allow-create
          default-first-option
          :loading="countriesLoading"
          placeholder="选择国家或手动输入 country"
          @visible-change="handleCountryDropdown"
        >
          <el-option
            v-for="country in countryOptions"
            :key="country.id"
            :label="countryOptionLabel(country)"
            :value="country.id"
          >
            <div class="country-option">
              <span>{{ country.name }}</span>
              <small>ID {{ country.id }}<template v-if="country.count !== null && country.count !== undefined"> · {{ country.count }} 个</template><template v-if="country.cost"> · 7天 ${{ country.cost }}</template></small>
            </div>
          </el-option>
        </el-select>
        <el-button @click="loadCountries">刷新国家</el-button>
        <el-button type="primary" @click="saveConfig">保存 service/country</el-button>
      </div>
      <p class="config-help">
        先填 service，例如 Any other 是 ot；国家列表会按当前 service 从 HeroSMS 拉取。价格为 7 天租用价格；下拉里没有某个国家，通常表示这个服务当前没有该国家号码。
      </p>
    </section>

    <section class="section">
      <div class="section-title">
        <h3>生成 HeroSMS 链接</h3>
        <div class="membership-control">
          <label for="hero-membership-days">会员天数</label>
          <el-input-number id="hero-membership-days" v-model="membershipDays" :min="0" :max="3650" controls-position="right" />
        </div>
      </div>
      <el-button type="primary" @click="generateLink">生成卡密和接码链接</el-button>
    </section>

    <section class="section">
      <div class="section-title">
        <h3>用已购买号码生成链接</h3>
        <div class="membership-control">
          <label for="hero-import-membership-days">会员天数</label>
          <el-input-number id="hero-import-membership-days" v-model="importForm.membershipDays" :min="0" :max="3650" controls-position="right" />
        </div>
      </div>
      <div class="import-grid">
        <el-input v-model="importForm.activationId" placeholder="Rent ID / orderId" />
        <el-input v-model="importForm.phone" placeholder="已购买手机号" />
        <el-input v-model="importForm.serviceCode" placeholder="service，例如 ot" />
        <el-input v-model="importForm.countryId" placeholder="country，例如 3" />
        <el-input v-model="importForm.smsCode" clearable placeholder="验证码，可不填" />
        <el-button type="primary" @click="importPurchasedNumber">生成已购号码链接</el-button>
      </div>
      <p class="config-help">
        手机号用于展示，Rent ID 用于继续向 HeroSMS 查询验证码；如果已有码，填入验证码后链接会直接显示结果。
      </p>
    </section>

    <section class="section">
      <div class="section-title">
        <h3>已购号码库</h3>
        <el-button :loading="purchasedNumbersLoading" @click="refreshPurchasedNumbers">刷新号码库</el-button>
      </div>
      <el-table :data="purchasedNumbersPageItems" border v-loading="purchasedNumbersLoading">
        <el-table-column prop="rentId" label="Rent ID" min-width="140" />
        <el-table-column prop="phone" label="手机号" min-width="160" />
        <el-table-column label="剩余时间" min-width="180">
          <template #default="{ row }">{{ formatPurchasedTime(row.remainingTime) }}</template>
        </el-table-column>
        <el-table-column label="激活状态" min-width="130">
          <template #default="{ row }">{{ formatPurchasedStatus(row.status) }}</template>
        </el-table-column>
        <el-table-column label="getStatus 返回" min-width="220">
          <template #default="{ row }">{{ formatActivationStatus(row) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="150">
          <template #default="{ row }">
            <el-button
              size="small"
              type="primary"
              plain
              :loading="resendingRentId === row.rentId"
              :disabled="!canResendPurchasedNumber(row)"
              @click="resendPurchasedNumber(row)"
            >
              重新发送短信
            </el-button>
          </template>
        </el-table-column>
        <template #empty>
          <span>{{ purchasedNumbersEmptyText }}</span>
        </template>
      </el-table>
      <div class="table-pagination">
        <el-pagination
          v-model:current-page="purchasedNumbersPage"
          v-model:page-size="purchasedNumbersPageSize"
          background
          :page-sizes="[10, 20, 50, 100]"
          :total="purchasedNumbersEstimatedTotal"
          layout="sizes, prev, pager, next"
          @size-change="handlePurchasedNumbersSizeChange"
          @current-change="loadPurchasedNumbers"
        />
      </div>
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
        <h3>HeroSMS 链接</h3>
      </div>
      <el-table :data="links" border>
        <el-table-column prop="id" label="ID" width="80" />
        <el-table-column prop="cardKey" label="卡密" min-width="180" />
        <el-table-column prop="status" label="状态" min-width="100" />
        <el-table-column label="会员天数" width="110">
          <template #default="{ row }">{{ formatMembershipDays(row.membershipDays) }}</template>
        </el-table-column>
        <el-table-column prop="tokenSuffix" label="Token尾号" min-width="110" />
        <el-table-column prop="expiresAt" label="过期时间" min-width="170" />
        <el-table-column label="操作" width="180">
          <template #default="{ row }">
            <el-button v-if="row.status === 'pending'" size="small" type="danger" @click="revoke(row)">撤销</el-button>
            <el-button v-if="canDeleteLink(row)" size="small" type="danger" plain @click="deleteLink(row)">删除</el-button>
            <span v-if="row.status !== 'pending' && !canDeleteLink(row)" class="disabled-action">-</span>
          </template>
        </el-table-column>
      </el-table>
    </section>

    <section class="section">
      <div class="section-title">
        <h3>最近 HeroSMS 任务</h3>
      </div>
      <el-table :data="attempts" border>
        <el-table-column prop="id" label="ID" width="80" />
        <el-table-column prop="phone" label="手机号" min-width="130" />
        <el-table-column prop="activationId" label="Rent ID" min-width="130" />
        <el-table-column prop="serviceCode" label="Service" width="90" />
        <el-table-column prop="countryId" label="Country" width="90" />
        <el-table-column prop="status" label="状态" min-width="100" />
        <el-table-column prop="smsCode" label="验证码" min-width="110" />
        <el-table-column prop="firstSmsSeconds" label="到码秒数" width="100" />
        <el-table-column prop="errorCode" label="错误码" min-width="120" />
        <el-table-column prop="errorMsg" label="错误" min-width="220" />
        <el-table-column label="日志" width="100">
          <template #default="{ row }">
            <el-button size="small" @click="showAttemptEvents(row)">查看</el-button>
          </template>
        </el-table-column>
      </el-table>
    </section>

    <el-dialog v-model="eventDialogVisible" title="HeroSMS 原始日志" width="820px">
      <div v-if="selectedAttempt" class="diagnostic-summary">
        <span>任务 ID：{{ selectedAttempt.id }}</span>
        <span>手机号：{{ selectedAttempt.phone || '-' }}</span>
        <span>Rent ID：{{ selectedAttempt.activationId || '-' }}</span>
        <span>轮询：{{ selectedAttempt.pollCount || 0 }}</span>
      </div>
      <el-table :data="attemptEvents" border v-loading="eventLoading">
        <el-table-column prop="eventType" label="事件" width="160" />
        <el-table-column prop="durationMs" label="耗时(ms)" width="100" />
        <el-table-column prop="createdAt" label="时间" width="180" />
        <el-table-column label="原始返回" min-width="360">
          <template #default="{ row }">
            <pre class="raw-response">{{ row.rawResponse || '-' }}</pre>
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { heroSmsApi } from '../services/api.js'

defineEmits(['back'])

const settings = ref({ configured: false, maskedApiKey: '', serviceCode: '', countryId: '' })
const stats = ref({})
const links = ref([])
const attempts = ref([])
const purchasedNumbers = ref([])
const purchasedNumbersLoading = ref(false)
const purchasedNumbersRawStatus = ref('')
const purchasedNumbersPage = ref(1)
const purchasedNumbersPageSize = ref(10)
const purchasedNumbersEstimatedTotal = ref(0)
const resendingRentId = ref('')
const apiKeyInput = ref('')
const serviceCode = ref('')
const countryId = ref('')
const countryOptions = ref([])
const countriesLoading = ref(false)
const membershipDays = ref(30)
const importForm = ref({
  activationId: '',
  phone: '',
  serviceCode: '',
  countryId: '',
  smsCode: '',
  membershipDays: 30
})
const lastGenerated = ref(null)
const eventDialogVisible = ref(false)
const eventLoading = ref(false)
const selectedAttempt = ref(null)
const attemptEvents = ref([])

const statItems = computed(() => [
  { key: 'totalLinks', label: '链接总数' },
  { key: 'pendingLinks', label: '待使用' },
  { key: 'receivingLinks', label: '接码中' },
  { key: 'usedLinks', label: '成功链接' },
  { key: 'successAttempts', label: '成功任务' },
  { key: 'timeoutAttempts', label: '超时任务' },
  { key: 'errorAttempts', label: '错误任务' },
  { key: 'avgSmsSeconds', label: '平均秒数' }
])

const lastGeneratedSmsUrl = computed(() => {
  const path = lastGenerated.value?.smsPath
  if (!path) return ''
  return `${window.location.origin}${path}`
})

const purchasedNumbersEmptyText = computed(() => {
  if (!settings.value.configured) return '请先配置 HeroSMS API Key'
  if (purchasedNumbersRawStatus.value === 'NO_NUMBERS') return '当前没有已租用号码'
  return '暂无数据'
})

const purchasedNumbersPageItems = computed(() => {
  return purchasedNumbers.value
})

const loadAll = async () => {
  await Promise.all([loadSettings(), loadStats(), loadLinks(), loadAttempts()])
  await Promise.all([loadCountries(), loadPurchasedNumbers()])
}

const loadSettings = async () => {
  const res = await heroSmsApi.getSettings(true)
  if (res.success) {
    settings.value = res.data || {}
    serviceCode.value = settings.value.serviceCode || ''
    countryId.value = settings.value.countryId || ''
    if (!importForm.value.serviceCode) importForm.value.serviceCode = serviceCode.value
    if (!importForm.value.countryId) importForm.value.countryId = countryId.value
  }
}

const loadCountries = async () => {
  if (!settings.value.configured) return
  countriesLoading.value = true
  try {
    const res = await heroSmsApi.getCountries(serviceCode.value)
    if (res.success && res.data?.items) {
      countryOptions.value = res.data.items
    } else {
      countryOptions.value = []
      ElMessage.error(res.message || '国家列表加载失败')
    }
  } finally {
    countriesLoading.value = false
  }
}

const loadStats = async () => {
  const res = await heroSmsApi.getStats()
  if (res.success) stats.value = res.data || {}
}

const loadLinks = async () => {
  const res = await heroSmsApi.getLinks()
  if (!res.success) return
  const data = res.data
  links.value = data && Array.isArray(data.items) ? data.items : []
}

const loadAttempts = async () => {
  const res = await heroSmsApi.getAttempts()
  if (res.success) attempts.value = res.data || []
}

const loadPurchasedNumbers = async () => {
  if (!settings.value.configured) {
    purchasedNumbers.value = []
    purchasedNumbersRawStatus.value = ''
    purchasedNumbersEstimatedTotal.value = 0
    return
  }
  purchasedNumbersLoading.value = true
  try {
    const res = await heroSmsApi.getPurchasedNumbers(purchasedNumbersPage.value, purchasedNumbersPageSize.value)
    if (res.success) {
      const data = res.data || {}
      purchasedNumbers.value = Array.isArray(data.items) ? data.items : []
      purchasedNumbersRawStatus.value = data.rawStatus || ''
      updatePurchasedNumbersTotal(data)
    } else {
      purchasedNumbers.value = []
      purchasedNumbersRawStatus.value = ''
      purchasedNumbersEstimatedTotal.value = 0
      ElMessage.error(res.message || '号码库加载失败')
    }
  } finally {
    purchasedNumbersLoading.value = false
  }
}

const refreshPurchasedNumbers = async () => {
  purchasedNumbersPage.value = 1
  await loadPurchasedNumbers()
}

const handlePurchasedNumbersSizeChange = async () => {
  purchasedNumbersPage.value = 1
  await loadPurchasedNumbers()
}

const updatePurchasedNumbersTotal = (data = {}) => {
  const beforeCurrentPage = (purchasedNumbersPage.value - 1) * purchasedNumbersPageSize.value
  if (typeof data.hasNext === 'boolean') {
    purchasedNumbersEstimatedTotal.value = data.hasNext
      ? beforeCurrentPage + purchasedNumbersPageSize.value + 1
      : beforeCurrentPage + purchasedNumbers.value.length
    return
  }
  const total = Number(data.total)
  if (Number.isFinite(total) && total >= 0) {
    purchasedNumbersEstimatedTotal.value = total
    return
  }
  const loaded = purchasedNumbers.value.length
  if (loaded === purchasedNumbersPageSize.value) {
    purchasedNumbersEstimatedTotal.value = beforeCurrentPage + purchasedNumbersPageSize.value + 1
  } else {
    purchasedNumbersEstimatedTotal.value = beforeCurrentPage + loaded
  }
}

const resendPurchasedNumber = async (row) => {
  const rentId = row?.rentId
  if (!rentId || !canResendPurchasedNumber(row)) return
  resendingRentId.value = rentId
  try {
    const statusForResend = String(row?.activationStatusRaw || '').startsWith('STATUS_OK:')
      ? row.activationStatusRaw
      : row.status
    const res = await heroSmsApi.resendPurchasedNumber(rentId, statusForResend)
    if (res.success) {
      ElMessage.success(res.message || '已请求重新发送短信')
      await loadPurchasedNumbers()
    } else {
      ElMessage.error(res.message || '重新发送失败')
    }
  } finally {
    resendingRentId.value = ''
  }
}

const saveApiKey = async () => {
  const res = await heroSmsApi.saveApiKey(apiKeyInput.value)
  if (res.success) {
    ElMessage.success(res.message || 'HeroSMS API Key 已保存')
    apiKeyInput.value = ''
    await loadSettings()
  } else {
    ElMessage.error(res.message || '保存失败')
  }
}

const saveConfig = async () => {
  const res = await heroSmsApi.saveConfig(serviceCode.value, countryId.value)
  if (res.success) {
    ElMessage.success(res.message || 'HeroSMS 配置已保存')
    await loadSettings()
    await loadCountries()
  } else {
    ElMessage.error(res.message || '保存失败')
  }
}

const generateLink = async () => {
  const res = await heroSmsApi.generateLink(membershipDays.value)
  if (res.success) {
    lastGenerated.value = res.data
    ElMessage.success(res.message || '生成成功')
    await Promise.all([loadLinks(), loadStats()])
  } else {
    ElMessage.error(res.message || '生成失败')
  }
}

const importPurchasedNumber = async () => {
  const payload = {
    activationId: importForm.value.activationId,
    phone: importForm.value.phone,
    serviceCode: importForm.value.serviceCode || serviceCode.value,
    countryId: importForm.value.countryId || countryId.value,
    smsCode: importForm.value.smsCode,
    membershipDays: importForm.value.membershipDays
  }
  const res = await heroSmsApi.importPurchasedNumber(payload)
  if (res.success) {
    lastGenerated.value = res.data
    ElMessage.success(res.message || '生成成功')
    importForm.value.activationId = ''
    importForm.value.phone = ''
    importForm.value.smsCode = ''
    await Promise.all([loadLinks(), loadAttempts(), loadStats()])
  } else {
    ElMessage.error(res.message || '导入失败')
  }
}

const revoke = async (row) => {
  await ElMessageBox.confirm(`确认撤销 HeroSMS 链接 ${row.id}？`, '撤销确认', { type: 'warning' })
  const res = await heroSmsApi.revokeLink(row.id)
  if (res.success) {
    ElMessage.success(res.message || '已撤销')
    await loadLinks()
  } else {
    ElMessage.error(res.message || '撤销失败')
  }
}

const deleteLink = async (row) => {
  await ElMessageBox.confirm(`确认删除 HeroSMS 链接 ${row.id}？相关任务和日志会一并删除。`, '删除确认', { type: 'warning' })
  const res = await heroSmsApi.deleteLink(row.id)
  if (res.success) {
    ElMessage.success(res.message || '已删除')
    await Promise.all([loadLinks(), loadAttempts(), loadStats()])
  } else {
    ElMessage.error(res.message || '删除失败')
  }
}

const showAttemptEvents = async (row) => {
  selectedAttempt.value = row
  eventDialogVisible.value = true
  eventLoading.value = true
  try {
    const res = await heroSmsApi.getAttemptEvents(row.id)
    attemptEvents.value = res.success ? (res.data || []) : []
  } finally {
    eventLoading.value = false
  }
}

const canDeleteLink = (row) => ['used', 'timeout', 'error', 'expired', 'revoked'].includes(row.status)

const handleCountryDropdown = (visible) => {
  if (visible && countryOptions.value.length === 0) {
    loadCountries()
  }
}

const countryOptionLabel = (country) => {
  const parts = [country.name || `国家 ${country.id}`, `ID ${country.id}`]
  if (country.count !== null && country.count !== undefined) parts.push(`${country.count}个`)
  if (country.cost) parts.push(`7天 $${country.cost}`)
  return parts.join(' · ')
}

const formatMembershipDays = (days) => {
  const value = Number(days || 0)
  return value > 0 ? `${value} 天` : '不显示'
}

const formatStat = (value, key) => {
  if (key === 'avgSmsSeconds') return `${Math.round(Number(value || 0))}s`
  return value || 0
}

const formatPurchasedTime = (value) => {
  return value || '-'
}

const formatPurchasedStatus = (status) => {
  const value = status === null || status === undefined ? '' : String(status).trim()
  if (!value) return '-'
  const labels = {
    '1': '等待短信',
    '3': '等待短信重新发送',
    '4': '等待短信',
    '6': '已确认代码',
    '8': '已取消'
  }
  return labels[value] ? `${value} ${labels[value]}` : `状态 ${value}`
}

const formatActivationStatus = (row) => {
  const raw = row?.activationStatusRaw === null || row?.activationStatusRaw === undefined
    ? ''
    : String(row.activationStatusRaw).trim()
  if (raw) return raw
  const error = row?.activationStatusCode === null || row?.activationStatusCode === undefined
    ? ''
    : String(row.activationStatusCode).trim()
  return error || '-'
}

const canResendPurchasedNumber = (row) => {
  const status = row?.status === null || row?.status === undefined ? '' : String(row.status).trim()
  const rawStatus = row?.activationStatusRaw === null || row?.activationStatusRaw === undefined
    ? ''
    : String(row.activationStatusRaw).trim()
  return Boolean(row?.rentId) && (status === '6' || rawStatus.startsWith('STATUS_OK:'))
}

const copy = async (text) => {
  if (!text) return
  try {
    if (navigator.clipboard && window.isSecureContext) {
      await navigator.clipboard.writeText(text)
    } else {
      fallbackCopy(text)
    }
    ElMessage.success('已复制')
  } catch (error) {
    try {
      fallbackCopy(text)
      ElMessage.success('已复制')
    } catch (fallbackError) {
      ElMessage.error('复制失败，请手动选中链接复制')
    }
  }
}

const fallbackCopy = (text) => {
  const textarea = document.createElement('textarea')
  textarea.value = text
  textarea.setAttribute('readonly', '')
  textarea.style.position = 'fixed'
  textarea.style.left = '-9999px'
  textarea.style.top = '0'
  document.body.appendChild(textarea)
  textarea.select()
  textarea.setSelectionRange(0, textarea.value.length)
  const ok = document.execCommand('copy')
  document.body.removeChild(textarea)
  if (!ok) {
    throw new Error('copy failed')
  }
}

onMounted(loadAll)
</script>

<style scoped>
.hero-sms-page {
  display: flex;
  flex-direction: column;
  gap: 1rem;
}

.toolbar,
.section-title,
.toolbar-actions,
.membership-control,
.token-status,
.diagnostic-summary {
  display: flex;
  align-items: center;
  gap: 0.75rem;
}

.toolbar {
  justify-content: space-between;
}

.toolbar h2,
.section-title h3 {
  margin: 0;
  color: #111827;
}

.toolbar p,
.section-title span {
  margin: 0.25rem 0 0;
  color: #6b7280;
}

.stats-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(130px, 1fr));
  gap: 0.75rem;
}

.stat-item,
.section,
.generated-box {
  background: #ffffff;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  padding: 1rem;
}

.stat-item span {
  display: block;
  color: #6b7280;
  font-size: 0.85rem;
  margin-bottom: 0.4rem;
}

.stat-item strong {
  color: #111827;
  font-size: 1.35rem;
}

.section-title {
  justify-content: space-between;
  margin-bottom: 0.9rem;
  flex-wrap: wrap;
}

.form-grid {
  display: grid;
  grid-template-columns: minmax(220px, 1fr) auto minmax(140px, 0.5fr) minmax(220px, 0.8fr) auto auto;
  gap: 0.75rem;
  align-items: center;
}

.import-grid {
  display: grid;
  grid-template-columns: minmax(150px, 1fr) minmax(180px, 1fr) minmax(120px, 0.7fr) minmax(120px, 0.7fr) minmax(120px, 0.7fr) auto;
  gap: 0.75rem;
  align-items: center;
}

.config-help {
  margin: 0.75rem 0 0;
  color: #6b7280;
  font-size: 0.9rem;
}

.country-option {
  display: flex;
  justify-content: space-between;
  gap: 0.75rem;
  width: 100%;
}

.country-option small {
  color: #6b7280;
}

.status-dot {
  width: 9px;
  height: 9px;
  border-radius: 50%;
  background: #ef4444;
}

.token-status.configured .status-dot {
  background: #10b981;
}

.token-status.warning .status-dot {
  background: #f59e0b;
}

.token-status code,
.balance {
  background: #f3f4f6;
  padding: 0.2rem 0.45rem;
  border-radius: 4px;
}

.token-warning {
  color: #b45309;
}

.generated-box p {
  margin: 0.35rem 0;
  word-break: break-all;
}

.raw-response {
  margin: 0;
  white-space: pre-wrap;
  word-break: break-all;
  font-family: Consolas, Monaco, monospace;
  font-size: 0.82rem;
}

.diagnostic-summary {
  flex-wrap: wrap;
  margin-bottom: 1rem;
  color: #374151;
}

.disabled-action {
  color: #9ca3af;
}

.table-pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 0.9rem;
}

@media (max-width: 960px) {
  .toolbar,
  .section-title {
    align-items: flex-start;
    flex-direction: column;
  }

  .form-grid {
    grid-template-columns: 1fr;
  }

  .import-grid {
    grid-template-columns: 1fr;
  }
}
</style>
