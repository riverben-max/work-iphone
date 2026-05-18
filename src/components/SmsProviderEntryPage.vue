<template>
  <div class="sms-provider-page">
    <template v-if="selectedProvider === 'home'">
      <div class="toolbar">
        <div>
          <h2>接码管理</h2>
          <p>选择要管理的接码平台；两个平台的数据和流程互相独立。</p>
        </div>
      </div>

      <div class="provider-grid">
        <button class="provider-card" @click="selectedProvider = 'd1'">
          <span class="provider-badge">旧平台</span>
          <strong>d1jiema 接码管理</strong>
          <span>手机号库、keyword、卡密链接与原 d1 接码任务。</span>
        </button>
        <button class="provider-card hero" @click="selectedProvider = 'hero'">
          <span class="provider-badge">新平台</span>
          <strong>HeroSMS 接码管理</strong>
          <span>API Key、service/country、动态购买号码与验证码任务。</span>
        </button>
      </div>
    </template>

    <template v-else-if="selectedProvider === 'd1'">
      <div class="sub-toolbar">
        <el-button @click="selectedProvider = 'home'">返回平台选择</el-button>
      </div>
      <PhoneSmsManagePage />
    </template>

    <template v-else>
      <HeroSmsManagePage @back="selectedProvider = 'home'" />
    </template>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import PhoneSmsManagePage from './PhoneSmsManagePage.vue'
import HeroSmsManagePage from './HeroSmsManagePage.vue'

const selectedProvider = ref('home')
</script>

<style scoped>
.sms-provider-page {
  width: 100%;
}

.toolbar,
.sub-toolbar {
  margin-bottom: 1.25rem;
}

.toolbar h2 {
  margin: 0;
  color: #111827;
  font-size: 1.5rem;
}

.toolbar p {
  margin: 0.35rem 0 0;
  color: #6b7280;
}

.provider-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(260px, 1fr));
  gap: 1rem;
}

.provider-card {
  min-height: 160px;
  text-align: left;
  border: 1px solid #d1d5db;
  border-radius: 8px;
  background: #ffffff;
  padding: 1.25rem;
  cursor: pointer;
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
  transition: border-color 0.2s, box-shadow 0.2s, transform 0.2s;
}

.provider-card:hover {
  border-color: #2563eb;
  box-shadow: 0 8px 24px rgba(37, 99, 235, 0.12);
  transform: translateY(-1px);
}

.provider-card.hero:hover {
  border-color: #059669;
  box-shadow: 0 8px 24px rgba(5, 150, 105, 0.12);
}

.provider-card strong {
  font-size: 1.25rem;
  color: #111827;
}

.provider-card span:last-child {
  color: #4b5563;
  line-height: 1.6;
}

.provider-badge {
  width: fit-content;
  padding: 0.25rem 0.55rem;
  border-radius: 999px;
  background: #eef2ff;
  color: #3730a3;
  font-size: 0.8rem;
  font-weight: 700;
}

.provider-card.hero .provider-badge {
  background: #ecfdf5;
  color: #047857;
}
</style>
