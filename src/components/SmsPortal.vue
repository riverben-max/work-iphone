<template>
  <main class="sms-portal">
    <section class="panel">
      <div class="header">
        <div class="header-left">
          <h1>验证码接收</h1>
          <span v-if="membershipDays > 0" class="card-badge">{{ membershipDays }}天会员卡</span>
        </div>
        <span class="status" :class="state">{{ statusText }}</span>
      </div>

      <!-- 倒计时区块：接码成功后显示 -->
      <div v-if="state === 'used' && membershipDays > 0" class="countdown-block">
        <p class="countdown-label">会员有效期剩余</p>
        <span v-if="countdown > 0" class="countdown-digits">{{ formattedCountdown }}</span>
        <span v-else class="countdown-digits expired-text">已到期</span>
        <p class="expire-hint">倒计时结束后此页面失效</p>
      </div>

      <!-- 会员已到期提示 -->
      <div v-if="state === 'expired'" class="expired-block">
        <p>您的会员已到期，此链接已失效。</p>
      </div>

      <div class="operation-tip">
        <strong>接码顺序</strong>
        <span>请先点击“开始接收验证码”，页面显示“接收中”后，再到目标应用获取验证码。顺序反了可能收不到短信。</span>
      </div>

      <div class="receive-count">
        <span>剩余接码次数</span>
        <strong>{{ remainingReceives }}/{{ maxSuccessCount }}</strong>
      </div>

      <div v-if="smsContent" class="sms-result">
        <div v-if="verificationCode" class="code-row">
          <span>验证码</span>
          <strong>{{ verificationCode }}</strong>
          <button type="button" class="copy-btn primary" @click="copyValue(verificationCode, '验证码已复制')">复制验证码</button>
        </div>
        <label>短信内容</label>
        <p>{{ smsContent }}</p>
      </div>

      <div v-if="isReceiving" class="waiting-box">
        正在等待短信，请勿关闭页面
      </div>

      <div v-if="phone" class="phone-box">
        <div class="phone-main">
          <span>请在目标应用填写此手机号</span>
          <div class="phone-value-row">
            <span class="country-code">+86</span>
            <strong>{{ phone }}</strong>
          </div>
        </div>
        <div class="phone-actions">
          <button type="button" class="copy-btn" @click="copyValue(phone, '手机号已复制')">复制手机号</button>
        </div>
      </div>

      <div v-if="errorMessage" class="error-box">
        {{ errorMessage }}
      </div>

      <div v-if="copyNotice" class="copy-notice" :class="copyNoticeType">
        {{ copyNotice }}
      </div>

      <button class="primary-btn" :disabled="loading || isReceiving || terminal" @click="startReceive">
        {{ buttonText }}
      </button>
    </section>
  </main>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { phoneSmsApi } from '../services/api.js'
import { copyToClipboard } from '../utils/clipboard.js'

// 从 URL 路径中健壮地提取 token，去除查询串、片段和后续路径段
const token = (() => {
  const match = window.location.pathname.match(/\/sms\/([^/?#]+)/)
  return match ? match[1] : ''
})()

const loading = ref(false)
const state = ref('idle')
const attemptId = ref(null)
const smsContent = ref('')
const errorMessage = ref('')
const membershipDays = ref(0)
const phone = ref('')
const copyNotice = ref('')
const copyNoticeType = ref('success')
const successCount = ref(0)
const maxSuccessCount = ref(2)
const remainingReceives = ref(2)
const usedAt = ref(null)       // ISO 字符串，接码成功时刻（来自服务端）
const countdown = ref(null)    // null = 未激活；≥0 = 剩余秒数
const attemptStartedAt = ref(null)

let timer = null
let countdownTimer = null
let copyTimer = null

const terminal = computed(() => ['success', 'error', 'revoked', 'expired'].includes(state.value) || (state.value === 'used' && remainingReceives.value <= 0))
const isReceiving = computed(() => state.value === 'receiving')
const canStartReceive = computed(() => ['idle', 'pending', 'timeout'].includes(state.value) || (state.value === 'used' && remainingReceives.value > 0))

const statusText = computed(() => {
  const map = {
    idle: '待开始',
    pending: '待开始',
    receiving: '接收中',
    success: '已收到',
    timeout: '已超时',
    error: '接收失败',
    used: '已使用',
    revoked: '已撤销',
    expired: '已过期'
  }
  return map[state.value] || state.value
})

const buttonText = computed(() => {
  if (loading.value) return '正在接收...'
  if (isReceiving.value) return '正在接收验证码...'
  if (state.value === 'timeout') return '重新接收验证码'
  if (state.value === 'used' && remainingReceives.value > 0) return '再次接收验证码'
  if (canStartReceive.value) return '开始接收验证码'
  return '接码已结束'
})

// 将秒数格式化为 DD天 HH:MM:SS
const formattedCountdown = computed(() => {
  const secs = countdown.value
  if (secs == null || secs < 0) return '--'
  const d = Math.floor(secs / 86400)
  const h = Math.floor((secs % 86400) / 3600)
  const m = Math.floor((secs % 3600) / 60)
  const s = secs % 60
  const pad = n => String(n).padStart(2, '0')
  return d > 0 ? `${d}天 ${pad(h)}:${pad(m)}:${pad(s)}` : `${pad(h)}:${pad(m)}:${pad(s)}`
})

const verificationCode = computed(() => {
  const text = smsContent.value || ''
  const keywordMatch = text.match(/(?:验证码|校验码|动态码|验证码为|code|Code|CODE)[^\d]{0,12}(\d{4,8})/)
  if (keywordMatch) return keywordMatch[1]
  const fallback = text.match(/\b\d{4,8}\b/)
  return fallback ? fallback[0] : ''
})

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

const startCountdown = () => {
  clearInterval(countdownTimer)
  const update = () => {
    if (!usedAt.value || membershipDays.value <= 0) {
      clearInterval(countdownTimer)
      return
    }
    const expiry = new Date(usedAt.value).getTime() + membershipDays.value * 86400000
    const remaining = Math.max(0, Math.floor((expiry - Date.now()) / 1000))
    countdown.value = remaining
    if (remaining === 0) {
      clearInterval(countdownTimer)
      state.value = 'expired'
    }
  }
  update()
  countdownTimer = setInterval(update, 1000)
}

const loadLinkInfo = async () => {
  if (!token) {
    errorMessage.value = '链接无效'
    state.value = 'error'
    return
  }
  try {
    const res = await phoneSmsApi.getLinkInfo(token)
    applyStatus(res)
    if (attemptId.value && isReceiving.value) {
      schedulePoll()
    }
  } catch (error) {
    state.value = 'error'
    errorMessage.value = error.message || '链接无效'
  }
}

const startReceive = async () => {
  if (!token) {
    errorMessage.value = '链接无效'
    state.value = 'error'
    return
  }
  loading.value = true
  errorMessage.value = ''
  if (state.value === 'timeout' || (state.value === 'used' && remainingReceives.value > 0)) {
    state.value = 'receiving'
    smsContent.value = ''
  }
  try {
    const res = await phoneSmsApi.start(token)
    applyStatus(res)
    if (res.attemptId && isReceiving.value) {
      attemptId.value = res.attemptId
      attemptStartedAt.value = Date.now()
      schedulePoll(500)
    }
  } catch (error) {
    state.value = 'error'
    errorMessage.value = error.message || '接码失败'
  } finally {
    loading.value = false
  }
}

const poll = async () => {
  if (!attemptId.value || terminal.value) return
  try {
    const res = await phoneSmsApi.getAttempt(token, attemptId.value)
    applyStatus(res)
    if (isReceiving.value) schedulePoll()
  } catch (error) {
    state.value = 'error'
    errorMessage.value = error.message || '查询接码状态失败'
  }
}

const schedulePoll = (delay = nextPollDelay()) => {
  clearTimeout(timer)
  timer = setTimeout(poll, delay)
}

const applyStatus = (res) => {
  // 修复运算符优先级 bug：原写法在 message 为空字符串时会跳过错误分支
  if (!res || (res.success === false && !res.bindingStatus && !res.attemptStatus)) {
    state.value = 'error'
    errorMessage.value = res?.message || res?.errorMsg || '接码失败'
    return
  }
  attemptId.value = res.attemptId || attemptId.value
  if (res.membershipDays !== undefined && res.membershipDays !== null) membershipDays.value = Number(res.membershipDays) || 0
  if (res.phone) phone.value = res.phone
  if (res.successCount !== undefined && res.successCount !== null) successCount.value = Number(res.successCount) || 0
  if (res.maxSuccessCount !== undefined && res.maxSuccessCount !== null) maxSuccessCount.value = Math.max(1, Number(res.maxSuccessCount) || 2)
  if (res.remainingReceives !== undefined && res.remainingReceives !== null) remainingReceives.value = Math.max(0, Number(res.remainingReceives) || 0)
  if (res.usedAt) usedAt.value = res.usedAt

  const next = res.bindingStatus === 'used' ? 'used' : (res.attemptStatus || res.bindingStatus || 'receiving')
  state.value = normalizeState(next)
  if (isReceiving.value && !attemptStartedAt.value) attemptStartedAt.value = Date.now()
  if (!isReceiving.value) attemptStartedAt.value = null
  if (res.smsContent) smsContent.value = res.smsContent
  errorMessage.value = res.errorMsg || ''

  // 进入 used 状态时启动会员倒计时
  if (state.value === 'used' && membershipDays.value > 0 && usedAt.value) {
    startCountdown()
  }
}

const normalizeState = (next) => {
  if (next === 'queued') return 'receiving'
  if (next === 'pending') return 'idle'
  return next
}

const nextPollDelay = () => {
  if (!attemptStartedAt.value) return 1500
  const elapsed = Date.now() - attemptStartedAt.value
  return elapsed < 30000 ? 1500 : 3000
}

onMounted(loadLinkInfo)

onUnmounted(() => {
  clearTimeout(timer)
  clearTimeout(copyTimer)
  clearInterval(countdownTimer)
})
</script>

<style scoped>
.sms-portal {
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

.card-badge {
  display: inline-block;
  padding: 3px 10px;
  border-radius: 12px;
  background: #ede9fe;
  color: #5b21b6;
  font-size: 13px;
  font-weight: 600;
  white-space: nowrap;
}

.status {
  padding: 4px 10px;
  border-radius: 4px;
  background: #e5e7eb;
  color: #374151;
  font-size: 13px;
  white-space: nowrap;
}

.status.success,
.status.used {
  background: #dcfce7;
  color: #166534;
}

.status.error,
.status.timeout,
.status.revoked,
.status.expired {
  background: #fee2e2;
  color: #991b1b;
}

.status.receiving {
  background: #dbeafe;
  color: #1d4ed8;
}

/* 倒计时区块 */
.countdown-block {
  border: 1px solid #ddd6fe;
  border-radius: 8px;
  background: #f5f3ff;
  padding: 18px 20px;
  margin-bottom: 18px;
  text-align: center;
}

.countdown-label {
  margin: 0 0 8px;
  color: #6b7280;
  font-size: 13px;
}

.countdown-digits {
  display: block;
  font-size: 28px;
  font-weight: 700;
  color: #4f46e5;
  letter-spacing: 2px;
  margin-bottom: 6px;
  font-variant-numeric: tabular-nums;
}

.expired-text {
  color: #dc2626;
}

.expire-hint {
  margin: 0;
  font-size: 12px;
  color: #9ca3af;
}

/* 已到期提示 */
.expired-block {
  border: 1px solid #fecaca;
  background: #fef2f2;
  border-radius: 6px;
  padding: 14px;
  margin-bottom: 18px;
  text-align: center;
  color: #991b1b;
  font-size: 14px;
}

.expired-block p {
  margin: 0;
}

.operation-tip {
  display: grid;
  grid-template-columns: auto 1fr;
  gap: 10px;
  border: 1px solid #bfdbfe;
  background: #eff6ff;
  border-radius: 6px;
  padding: 12px;
  margin-bottom: 18px;
  color: #1e40af;
  line-height: 1.5;
}

.operation-tip strong {
  white-space: nowrap;
  font-size: 13px;
}

.operation-tip span {
  font-size: 13px;
}

.sms-result {
  border: 1px solid #d1d5db;
  border-radius: 6px;
  padding: 16px;
  margin-bottom: 18px;
  background: #f9fafb;
}

.code-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.code-row {
  border: 1px solid #ddd6fe;
  border-radius: 6px;
  background: #faf5ff;
  padding: 10px 12px;
  margin-bottom: 14px;
}

.code-row span {
  color: #6b7280;
  font-size: 13px;
}

.code-row strong {
  flex: 1;
  color: #5b21b6;
  font-size: 22px;
  letter-spacing: 1px;
  font-variant-numeric: tabular-nums;
}

.receive-count {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  border: 1px solid #ddd6fe;
  background: #faf5ff;
  border-radius: 6px;
  padding: 12px;
  margin-bottom: 18px;
}

.receive-count span {
  color: #6b7280;
  font-size: 13px;
}

.receive-count strong {
  color: #5b21b6;
  font-size: 18px;
}

.sms-result label {
  display: block;
  color: #6b7280;
  font-size: 13px;
  margin-bottom: 8px;
}

.sms-result p {
  margin: 0;
  color: #111827;
  line-height: 1.6;
  word-break: break-word;
}

.waiting-box {
  border: 1px solid #bfdbfe;
  color: #1d4ed8;
  background: #eff6ff;
  border-radius: 6px;
  padding: 12px;
  margin-bottom: 18px;
  text-align: center;
  font-size: 14px;
}

.phone-box {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  border: 1px solid #e5e7eb;
  background: #f9fafb;
  border-radius: 6px;
  padding: 12px;
  margin-bottom: 18px;
}

.phone-main {
  min-width: 0;
  flex: 1;
}

.phone-main > span {
  display: block;
  color: #6b7280;
  font-size: 13px;
  margin-bottom: 8px;
}

.phone-value-row {
  display: flex;
  align-items: end;
  gap: 12px;
  min-width: 0;
}

.country-code {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 72px;
  height: 34px;
  border: 1px solid #d1d5db;
  border-radius: 6px;
  background: #ffffff;
  color: #111827;
  font-size: 15px;
  box-sizing: border-box;
}

.phone-box strong {
  color: #111827;
  font-size: 18px;
  letter-spacing: 1px;
  line-height: 34px;
  word-break: break-all;
}

.phone-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  justify-content: flex-end;
}

.copy-btn {
  border: 1px solid #d1d5db;
  border-radius: 6px;
  background: #ffffff;
  color: #374151;
  cursor: pointer;
  font-size: 13px;
  height: 32px;
  padding: 0 10px;
  white-space: nowrap;
}

.copy-btn:hover {
  border-color: #93c5fd;
  color: #1d4ed8;
}

.copy-btn.primary {
  border-color: #c4b5fd;
  color: #5b21b6;
}

.copy-notice {
  border-radius: 6px;
  padding: 10px 12px;
  margin-bottom: 18px;
  text-align: center;
  font-size: 13px;
}

.copy-notice.success {
  border: 1px solid #bbf7d0;
  background: #f0fdf4;
  color: #166534;
}

.copy-notice.error {
  border: 1px solid #fecaca;
  background: #fef2f2;
  color: #991b1b;
}

.error-box {
  border: 1px solid #fecaca;
  color: #991b1b;
  background: #fef2f2;
  border-radius: 6px;
  padding: 12px;
  margin-bottom: 18px;
}

.primary-btn {
  width: 100%;
  height: 44px;
  border: none;
  border-radius: 6px;
  background: #111827;
  color: #ffffff;
  font-weight: 600;
  cursor: pointer;
}

.primary-btn:disabled {
  background: #9ca3af;
  cursor: not-allowed;
}

@media (max-width: 640px) {
  .panel {
    padding: 22px;
  }

  .operation-tip {
    grid-template-columns: 1fr;
  }

  .code-row,
  .phone-box {
    align-items: stretch;
    flex-direction: column;
  }

  .phone-value-row {
    align-items: stretch;
    flex-direction: column;
  }

  .phone-box strong {
    line-height: 1.4;
  }

  .phone-actions {
    justify-content: stretch;
  }

  .phone-actions .copy-btn,
  .code-row .copy-btn {
    width: 100%;
  }
}
</style>
