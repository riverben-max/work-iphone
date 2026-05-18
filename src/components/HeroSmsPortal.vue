<template>
  <main class="hero-portal">
    <section class="panel">
      <div class="header">
        <div class="header-left">
          <h1>验证码接收</h1>
          <span v-if="membershipDays > 0" class="card-badge">{{ membershipDays }}天会员卡</span>
          <span class="provider-badge">HeroSMS</span>
        </div>
        <span class="status" :class="state">{{ statusText }}</span>
      </div>

      <div class="operation-tip">
        <strong>{{ phone ? '已绑定手机号' : '接码顺序' }}</strong>
        <span>{{ operationTipText }}</span>
      </div>

      <div class="phone-box" :class="{ empty: !phone }">
        <div class="phone-main">
          <span>{{ phone ? '请在目标应用填写此手机号' : '手机号' }}</span>
          <div class="phone-value-row">
            <span v-if="displayPhoneCountryCode" class="phone-country-code">{{ displayPhoneCountryCode }}</span>
            <strong>{{ displayPhoneNumber || '开始接码并购买成功后显示' }}</strong>
          </div>
          <small v-if="phone && rentDurationNote" class="rent-duration-note">{{ rentDurationNote }}</small>
          <small v-if="formattedRentExpiresAt" class="rent-expiry">号码有效期至：{{ formattedRentExpiresAt }}</small>
        </div>
        <div class="phone-actions">
          <button type="button" class="copy-btn" :disabled="!displayPhoneNumber" @click="copyValue(displayPhoneNumber, '手机号已复制')">复制手机号</button>
        </div>
      </div>

      <div v-if="smsCode" class="sms-result">
        <div class="code-row">
          <span>验证码</span>
          <strong>{{ smsCode }}</strong>
          <button type="button" class="copy-btn primary" @click="copyValue(smsCode, '验证码已复制')">复制验证码</button>
        </div>
        <label>HeroSMS 返回</label>
        <p>{{ smsContent || smsCode }}</p>
      </div>

      <div v-if="isReceiving" class="waiting-box">
        {{ phone ? '正在等待短信，请勿关闭页面' : '正在向 HeroSMS 分配手机号，请稍候' }}
      </div>

      <div v-if="errorMessage" class="error-box">
        <strong>{{ friendlyErrorTitle }}</strong>
        <span>{{ friendlyErrorMessage }}</span>
      </div>

      <div v-if="copyNotice" class="copy-notice" :class="copyNoticeType">
        {{ copyNotice }}
      </div>

      <button class="primary-btn" :disabled="buttonDisabled" @click="startReceive">
        {{ buttonText }}
      </button>

      <div v-if="attemptId" class="attempt-info">
        <span>任务 ID：{{ attemptId }}</span>
        <span>轮询次数：{{ pollCount }}</span>
      </div>
    </section>
  </main>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { heroSmsApi } from '../services/api.js'
import { copyToClipboard } from '../utils/clipboard.js'

const token = (() => {
  const match = window.location.pathname.match(/\/hero-sms\/([^/?#]+)/)
  return match ? decodeURIComponent(match[1]) : ''
})()

const linkStatus = ref('')
const attemptStatus = ref('')
const attemptId = ref(null)
const membershipDays = ref(0)
const phone = ref('')
const phoneCountryCode = ref('')
const phoneLocalNumber = ref('')
const rentExpiresAt = ref('')
const rentHours = ref(0)
const configuredRentHours = ref(168)
const smsCode = ref('')
const smsContent = ref('')
const errorMessage = ref('')
const errorCode = ref('')
const pollCount = ref(0)
const loading = ref(false)
const nextPollMs = ref(3000)
const copyNotice = ref('')
const copyNoticeType = ref('success')
let timer = null
let copyTimer = null

const state = computed(() => normalizeState(attemptStatus.value || linkStatus.value || 'idle'))
const isReceiving = computed(() => state.value === 'receiving')
const terminal = computed(() => ['used', 'success', 'error', 'expired', 'revoked'].includes(state.value))
const displayPhoneCountryCode = computed(() => phoneCountryCode.value)
const displayPhoneNumber = computed(() => phoneLocalNumber.value || phone.value)
const formattedRentExpiresAt = computed(() => formatDateTime(rentExpiresAt.value))
const rentDurationLabel = computed(() => formatHours(rentHours.value || configuredRentHours.value))
const rentDurationNote = computed(() => {
  if (!rentHours.value) return ''
  if (configuredRentHours.value && rentHours.value < configuredRentHours.value) {
    return `当前使用最高可用租期：${rentDurationLabel.value}`
  }
  return `租期：${rentDurationLabel.value}`
})

const statusText = computed(() => {
  const map = {
    idle: '待开始',
    pending: '待开始',
    receiving: phone.value ? '等待验证码' : '分配号码中',
    success: '已收到',
    used: '已收到',
    timeout: '已超时',
    error: '接码失败',
    expired: '已过期',
    revoked: '已撤销',
    missing: '链接无效'
  }
  return map[state.value] || state.value
})

const operationTipText = computed(() => {
  if (phone.value && smsCode.value) return '此链接已绑定已购买号码，并且验证码已经收到。'
  if (phone.value) return `此链接已绑定 ${rentDurationLabel.value}租用号码，请在目标应用填写手机号并等待验证码。`
  return '请先点击“开始接收验证码”，页面显示手机号后，再到目标应用填写手机号并获取验证码。'
})

const buttonText = computed(() => {
  if (loading.value) return '正在接收...'
  if (isReceiving.value) return phone.value ? '正在等待验证码...' : '正在分配手机号...'
  if (smsCode.value) return '接码完成'
  if (state.value === 'timeout') return '重新接收验证码'
  if (state.value === 'error') return '接码已结束'
  if (state.value === 'expired') return '链接已过期'
  if (state.value === 'revoked') return '链接已撤销'
  return '开始接收验证码'
})

const buttonDisabled = computed(() => !token || loading.value || isReceiving.value || smsCode.value || terminal.value)

const friendlyErrorTitle = computed(() => {
  if (errorCode.value === 'NO_BALANCE' || errorMessage.value.includes('NO_BALANCE')) return 'HeroSMS 余额不足'
  if (errorCode.value === 'NO_NUMBERS' || errorMessage.value.includes('NO_NUMBERS')) return 'HeroSMS 暂无可用号码'
  if (errorCode.value === 'BAD_SERVICE' || errorMessage.value.includes('BAD_SERVICE')) return 'HeroSMS service 配置错误'
  if (errorCode.value === 'CHANNELS_LIMIT' || errorMessage.value.includes('CHANNELS_LIMIT')) return 'HeroSMS 账号并发受限'
  if (errorCode.value === 'BAD_KEY' || errorMessage.value.includes('BAD_KEY')) return 'HeroSMS API Key 错误'
  if (errorCode.value === 'SERVER_ERROR' || errorMessage.value.includes('SERVER_ERROR')) return 'HeroSMS 服务端错误'
  if (errorCode.value === 'CANT_CANCEL' || errorMessage.value.includes('CANT_CANCEL')) return 'HeroSMS 租用状态不可取消'
  if (errorCode.value === 'BAD_DURATION' || errorMessage.value.includes('BAD_DURATION')) return 'HeroSMS 租用时长不支持'
  return '接码失败'
})

const friendlyErrorMessage = computed(() => {
  if (errorCode.value === 'NO_BALANCE' || errorMessage.value.includes('NO_BALANCE')) {
    return '平台没有成功购买号码，所以这里不会显示手机号。请先给 HeroSMS 账号充值后重新生成或重试接码链接。'
  }
  if (errorCode.value === 'NO_NUMBERS' || errorMessage.value.includes('NO_NUMBERS')) {
    return 'HeroSMS 当前没有符合配置的 7 天租用号码。请稍后重试，或在管理页调整 service/country。'
  }
  if (errorCode.value === 'BAD_SERVICE' || errorMessage.value.includes('BAD_SERVICE')) {
    return 'HeroSMS 不接受当前 service 配置。请在管理页确认 service/country 是否支持租用。'
  }
  if (errorCode.value === 'CHANNELS_LIMIT' || errorMessage.value.includes('CHANNELS_LIMIT')) {
    return 'HeroSMS 账号当前可同时租用的号码已达上限，请稍后再试。'
  }
  if (errorCode.value === 'BAD_DURATION' || errorMessage.value.includes('BAD_DURATION')) {
    return 'HeroSMS 当前 service/country 不接受配置的 7 天租用时长。请在 HeroSMS 后台确认该国家和服务是否支持 7 天租用。'
  }
  return errorMessage.value
})

const loadInfo = async () => {
  if (!token) {
    errorMessage.value = 'HeroSMS 链接无效'
    linkStatus.value = 'missing'
    return
  }
  try {
    const res = await heroSmsApi.getLinkInfo(token)
    applyStatus(res)
    if (attemptId.value && isReceiving.value) {
      scheduleNextPoll()
    }
  } catch (error) {
    linkStatus.value = 'error'
    errorMessage.value = error.message || '链接加载失败'
  }
}

const startReceive = async () => {
  if (!token) {
    errorMessage.value = 'HeroSMS 链接无效'
    linkStatus.value = 'missing'
    return
  }
  loading.value = true
  errorMessage.value = ''
  errorCode.value = ''
  try {
    const res = await heroSmsApi.start(token)
    applyStatus(res)
    if (attemptId.value && isReceiving.value) startPolling()
  } catch (error) {
    attemptStatus.value = 'error'
    errorMessage.value = error.message || '开始接码失败'
  } finally {
    loading.value = false
  }
}

const poll = async () => {
  if (!attemptId.value || terminal.value) return
  try {
    const res = await heroSmsApi.getAttempt(token, attemptId.value)
    applyStatus(res)
    if (isReceiving.value) {
      scheduleNextPoll()
    } else {
      stopPolling()
    }
  } catch (error) {
    attemptStatus.value = 'error'
    errorMessage.value = error.message || '查询接码状态失败'
    stopPolling()
  }
}

const applyStatus = (res) => {
  const data = res?.data || res
  if (!data || (data.success === false && data.message)) {
    attemptStatus.value = 'error'
    errorMessage.value = data?.message || res?.message || '接码失败'
    return
  }
  linkStatus.value = data.linkStatus || data.status || linkStatus.value
  attemptStatus.value = data.attemptStatus || attemptStatus.value
  attemptId.value = data.attemptId || attemptId.value
  membershipDays.value = Number(data.membershipDays || membershipDays.value || 0)
  phone.value = data.phone || phone.value || ''
  phoneCountryCode.value = data.phoneCountryCode || phoneCountryCode.value || ''
  phoneLocalNumber.value = data.phoneLocalNumber || phoneLocalNumber.value || ''
  rentExpiresAt.value = data.rentExpiresAt || rentExpiresAt.value || ''
  rentHours.value = positiveNumber(data.rentHours) || rentHours.value || 0
  configuredRentHours.value = positiveNumber(data.configuredRentHours) || configuredRentHours.value || 168
  smsCode.value = data.smsCode || smsCode.value || ''
  smsContent.value = data.smsContent || smsContent.value || ''
  pollCount.value = data.pollCount || 0
  errorCode.value = data.errorCode || ''
  nextPollMs.value = Math.max(1000, Number(data.nextPollMs || 3000))
  errorMessage.value = data.errorMsg || ''
}

const normalizeState = (value) => {
  if (value === 'queued') return 'receiving'
  if (value === 'pending') return 'idle'
  if (value === 'success') return 'used'
  return value
}

const formatDateTime = (value) => {
  if (!value) return ''
  const text = String(value).replace('T', ' ')
  return text.length >= 16 ? text.slice(0, 16) : text
}

const positiveNumber = (value) => {
  const number = Number(value)
  return Number.isFinite(number) && number > 0 ? number : 0
}

const formatHours = (hours) => {
  const value = positiveNumber(hours)
  if (!value) return '7 天'
  if (value % 24 === 0) return `${value / 24} 天`
  return `${value} 小时`
}

const startPolling = () => {
  stopPolling()
  poll()
}

const scheduleNextPoll = () => {
  stopPolling()
  timer = window.setTimeout(poll, nextPollMs.value)
}

const stopPolling = () => {
  if (timer) {
    window.clearTimeout(timer)
    timer = null
  }
}

const showCopyNotice = (message, type = 'success') => {
  copyNotice.value = message
  copyNoticeType.value = type
  clearTimeout(copyTimer)
  copyTimer = setTimeout(() => {
    copyNotice.value = ''
  }, 1800)
}

const copyValue = async (value, successMessage) => {
  const ok = await copyToClipboard(value)
  showCopyNotice(ok ? successMessage : '复制失败，请手动复制', ok ? 'success' : 'error')
}

onMounted(loadInfo)

onUnmounted(() => {
  stopPolling()
  clearTimeout(copyTimer)
})
</script>

<style scoped>
.hero-portal {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #f3f4f6;
  padding: 24px;
  box-sizing: border-box;
}

.panel {
  width: min(560px, 100%);
  background: #ffffff;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  padding: 28px;
  box-shadow: 0 8px 24px rgba(15, 23, 42, 0.08);
}

.header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 24px;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

h1 {
  margin: 0;
  font-size: 24px;
  color: #111827;
}

.card-badge,
.provider-badge,
.status {
  display: inline-flex;
  align-items: center;
  min-height: 28px;
  padding: 0 10px;
  border-radius: 999px;
  font-size: 13px;
  font-weight: 700;
}

.card-badge {
  background: #eef2ff;
  color: #3730a3;
}

.provider-badge {
  background: #ecfdf5;
  color: #047857;
}

.status {
  background: #f3f4f6;
  color: #374151;
}

.status.receiving {
  background: #eff6ff;
  color: #1d4ed8;
}

.status.used,
.status.success {
  background: #ecfdf5;
  color: #047857;
}

.status.error,
.status.timeout,
.status.expired,
.status.revoked {
  background: #fef2f2;
  color: #b91c1c;
}

.operation-tip {
  display: grid;
  gap: 6px;
  padding: 14px;
  border: 1px solid #dbeafe;
  border-radius: 8px;
  background: #eff6ff;
  color: #1f2937;
  margin-bottom: 16px;
}

.operation-tip span {
  color: #4b5563;
  line-height: 1.6;
}

.phone-box,
.sms-result,
.waiting-box,
.error-box,
.copy-notice,
.attempt-info {
  margin-top: 16px;
}

.phone-box {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  border: 1px solid #d1fae5;
  border-radius: 8px;
  padding: 16px;
  background: #f0fdf4;
}

.phone-box.empty {
  border-color: #e5e7eb;
  background: #f9fafb;
}

.phone-main {
  min-width: 0;
}

.phone-main > span {
  display: block;
  color: #4b5563;
  font-size: 13px;
  margin-bottom: 8px;
}

.phone-value-row strong {
  color: #111827;
  font-size: 22px;
  word-break: break-all;
}

.phone-value-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.phone-country-code {
  display: inline-flex;
  align-items: center;
  min-height: 30px;
  padding: 0 10px;
  border-radius: 6px;
  background: #ffffff;
  border: 1px solid #bbf7d0;
  color: #047857;
  font-size: 18px;
  font-weight: 800;
}

.rent-expiry {
  display: block;
  margin-top: 8px;
  color: #047857;
  font-size: 13px;
  font-weight: 700;
}

.rent-duration-note {
  display: block;
  margin-top: 8px;
  color: #0369a1;
  font-size: 13px;
  font-weight: 700;
}

.phone-box.empty .phone-value-row strong {
  color: #9ca3af;
  font-size: 16px;
}

.copy-btn {
  border: 1px solid #d1d5db;
  background: #ffffff;
  color: #111827;
  border-radius: 6px;
  padding: 8px 12px;
  cursor: pointer;
  font-weight: 700;
  white-space: nowrap;
}

.copy-btn:disabled {
  cursor: not-allowed;
  color: #9ca3af;
  background: #f3f4f6;
}

.copy-btn.primary {
  border-color: #059669;
  background: #059669;
  color: #ffffff;
}

.sms-result {
  border: 1px solid #bbf7d0;
  border-radius: 8px;
  padding: 16px;
  background: #f0fdf4;
}

.code-row {
  display: grid;
  grid-template-columns: auto 1fr auto;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}

.code-row strong {
  font-size: 28px;
  letter-spacing: 2px;
  color: #047857;
}

.sms-result label {
  display: block;
  color: #4b5563;
  font-size: 13px;
  margin-bottom: 6px;
}

.sms-result p {
  margin: 0;
  color: #111827;
  line-height: 1.6;
  word-break: break-word;
}

.waiting-box {
  padding: 14px;
  border-radius: 8px;
  background: #fffbeb;
  color: #92400e;
  text-align: center;
  font-weight: 700;
}

.error-box {
  display: grid;
  gap: 6px;
  padding: 14px;
  border-radius: 8px;
  background: #fef2f2;
  color: #b91c1c;
}

.error-box span {
  line-height: 1.6;
}

.copy-notice {
  padding: 10px 12px;
  border-radius: 8px;
  text-align: center;
  font-weight: 700;
}

.copy-notice.success {
  background: #ecfdf5;
  color: #047857;
}

.copy-notice.error {
  background: #fef2f2;
  color: #b91c1c;
}

.primary-btn {
  width: 100%;
  margin-top: 18px;
  border: none;
  border-radius: 8px;
  background: #059669;
  color: #ffffff;
  font-weight: 800;
  font-size: 16px;
  padding: 14px 16px;
  cursor: pointer;
}

.primary-btn:disabled {
  background: #9ca3af;
  cursor: not-allowed;
}

.attempt-info {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding-top: 14px;
  border-top: 1px solid #e5e7eb;
  color: #4b5563;
}

@media (max-width: 520px) {
  .panel {
    padding: 20px;
  }

  .header,
  .phone-box,
  .attempt-info {
    flex-direction: column;
    align-items: flex-start;
  }

  .code-row {
    grid-template-columns: 1fr;
  }
}
</style>
