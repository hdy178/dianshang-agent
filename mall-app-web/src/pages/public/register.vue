<template>
  <view class="container auth-page">
    <view class="auth-header">
      <button class="brand-lockup" aria-label="返回商城首页" @click="goHome">
        <text class="brand-mark">M</text>
        <view class="brand-copy"><text class="brand-name">Mall</text><text class="brand-caption">品质生活商城</text></view>
      </button>
      <view class="header-divider"></view>
      <text class="header-title">{{ pageMode === 'register' ? '用户注册' : '体验账号' }}</text>
      <button class="header-help" @click="goLogin">已有账号，立即登录</button>
    </view>

    <view class="auth-main">
      <view class="auth-shell">
        <view class="auth-benefits">
          <text class="benefit-kicker">JOIN MALL</text>
          <text class="benefit-title">一个账号，连接完整商城服务</text>
          <text class="benefit-description">注册后即可收藏商品、同步购物车、管理订单，并让 AI 导购根据您的需求持续提供服务。</text>
          <view class="benefit-list">
            <view class="benefit-item"><text class="step-index">1</text><view><text class="benefit-name">手机验证</text><text class="benefit-note">验证码经已配置的短信服务商发送</text></view></view>
            <view class="benefit-item"><text class="step-index">2</text><view><text class="benefit-name">创建账号</text><text class="benefit-note">用户名和手机号均经过唯一性校验</text></view></view>
            <view class="benefit-item"><text class="step-index">3</text><view><text class="benefit-name">开始购物</text><text class="benefit-note">登录后即可使用购物与智能导购能力</text></view></view>
          </view>
        </view>

        <view v-if="pageMode === 'register'" class="auth-card register-card">
          <view class="card-heading"><text class="card-title">创建商城账号</text><text class="card-subtitle">请填写真实手机号完成安全验证</text></view>
          <view class="form-grid">
            <view class="form-field">
              <text class="field-label">用户名</text>
              <view class="input-frame"><input v-model="formData.username" type="text" placeholder="请输入用户名" :maxlength="32" autocomplete="username" /></view>
              <text class="field-hint">4-32 位字母、数字或下划线</text>
            </view>
            <view class="form-field">
              <text class="field-label">手机号</text>
              <view class="input-frame"><input v-model="formData.telephone" type="number" placeholder="请输入手机号" :maxlength="11" autocomplete="tel" /></view>
            </view>
            <view class="form-field">
              <text class="field-label">设置密码</text>
              <view class="input-frame password-frame">
                <input v-model="formData.password" placeholder="8-18位不含特殊字符的数字、字母组合" :maxlength="72" :password="!showPassword" autocomplete="new-password" />
                <button class="password-toggle" @click="showPassword = !showPassword">{{ showPassword ? '隐藏' : '显示' }}</button>
              </view>
            </view>
            <view class="form-field">
              <text class="field-label">短信验证码</text>
              <view class="auth-code-row">
                <view class="input-frame code-input"><input v-model="formData.authCode" type="number" placeholder="请输入验证码" :maxlength="6" autocomplete="one-time-code" /></view>
                <button class="get-code-btn" :disabled="countdown > 0 || sendingCode" @click="handleGetAuthCode">
                  {{ sendingCode ? '发送中…' : countdown > 0 ? `${countdown}s 后重试` : '获取验证码' }}
                </button>
              </view>
              <view v-if="smsNotice" class="sms-status" role="status"><text class="status-mark">✓</text><text>{{ smsNotice }}</text></view>
            </view>
          </view>
          <button class="confirm-btn" :disabled="registering" @click="handleRegister">{{ registering ? '正在创建…' : '同意协议并注册' }}</button>
          <view class="agreement">注册即表示您同意《用户服务协议》和《隐私政策》</view>
          <view class="card-actions"><text>已有商城账号？</text><button class="text-link strong" @click="goLogin">直接登录</button></view>
        </view>

        <view v-else class="auth-card experience-card">
          <view class="card-heading"><text class="card-title">获取体验账号</text><text class="card-subtitle">扫描二维码，按页面提示获取演示账号</text></view>
          <image class="experience-qr" src="/static/qrcode_for_macrozheng_258.jpg" mode="aspectFit" />
          <view class="experience-help"><text>扫码关注后回复“会员”</text><text>体验结束后请勿保留测试数据</text></view>
          <button class="confirm-btn secondary" @click="pageMode = 'register'">使用手机号注册</button>
          <view class="card-actions centered"><button class="text-link strong" @click="goLogin">返回账号登录</button></view>
        </view>
      </view>
    </view>

    <view class="auth-footer"><text>Copyright © Mall 商城</text><text>验证码仅用于账号安全验证，请勿转发</text></view>
  </view>
</template>

<script setup lang="ts">
import { onUnmounted, ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getAuthCodeAPI, registerAPI } from '@/apis/member'
import type { RegisterParam } from '@/types/member'

const pageMode = ref<'qrcode' | 'register'>('qrcode')
const formData = ref<RegisterParam>({ username: '', password: '', telephone: '', authCode: '' })
const registering = ref(false)
const sendingCode = ref(false)
const showPassword = ref(false)
const countdown = ref(0)
const smsNotice = ref('')
let countdownTimer: ReturnType<typeof setInterval> | null = null

onLoad(options => { pageMode.value = options?.mode === 'register' ? 'register' : 'qrcode' })
onUnmounted(() => { if (countdownTimer) clearInterval(countdownTimer) })

const maskTelephone = (telephone: string) => `${telephone.slice(0, 3)}****${telephone.slice(-4)}`

const smsErrorMessage = (error: any) => {
  const code = error?.data?.message || error?.data?.data?.message || error?.message
  if (code === 'SMS_RATE_LIMITED') return '请求过于频繁，请稍后重试'
  if (code === 'SMS_PROVIDER_REJECTED') return '短信服务商拒绝发送，请核对手机号后重试'
  if (code === 'SMS_PROVIDER_UNAVAILABLE') return '短信服务暂时不可用，请稍后重试'
  return '验证码发送失败，请稍后重试'
}

const handleGetAuthCode = async () => {
  const telephone = formData.value.telephone.trim()
  if (!/^1[3-9]\d{9}$/.test(telephone)) {
    uni.showToast({ title: telephone ? '手机号格式不正确' : '请输入手机号', icon: 'none' })
    return
  }
  sendingCode.value = true
  smsNotice.value = ''
  try {
    const response = await getAuthCodeAPI(telephone)
    const result = String(response.data || '')
    if (/^\d{6}$/.test(result)) {
      smsNotice.value = '本地调试验证码已生成'
      uni.showToast({ title: `验证码：${result}`, icon: 'none', duration: 5000 })
    } else {
      smsNotice.value = `验证码已发送至 ${maskTelephone(telephone)}`
      uni.showToast({ title: '验证码已发送', icon: 'success' })
    }
    startCountdown()
  } catch (error) {
    uni.showToast({ title: smsErrorMessage(error), icon: 'none' })
  } finally {
    sendingCode.value = false
  }
}

const handleRegister = async () => {
  const username = formData.value.username.trim()
  const telephone = formData.value.telephone.trim()
  const { password, authCode } = formData.value
  if (!/^[A-Za-z0-9_]{4,32}$/.test(username)) {
    uni.showToast({ title: '用户名需为 4-32 位字母、数字或下划线', icon: 'none' })
    return
  }
  if (!/^1[3-9]\d{9}$/.test(telephone)) {
    uni.showToast({ title: '请输入正确的手机号', icon: 'none' })
    return
  }
  if (password.length < 8 || password.length > 72) {
    uni.showToast({ title: '密码长度需为 8-72 位', icon: 'none' })
    return
  }
  if (!/^\d{6}$/.test(authCode)) {
    uni.showToast({ title: '请输入 6 位短信验证码', icon: 'none' })
    return
  }
  registering.value = true
  try {
    await registerAPI({ username, telephone, password, authCode })
    uni.showToast({ title: '注册成功', icon: 'success' })
    setTimeout(() => uni.redirectTo({ url: '/pages/public/login' }), 900)
  } catch (error: any) {
    const message = error?.data?.message || error?.data?.data?.message || '注册失败，请检查信息后重试'
    uni.showToast({ title: message, icon: 'none' })
  } finally {
    registering.value = false
  }
}

const startCountdown = () => {
  countdown.value = 60
  if (countdownTimer) clearInterval(countdownTimer)
  countdownTimer = setInterval(() => {
    countdown.value -= 1
    if (countdown.value <= 0 && countdownTimer) {
      clearInterval(countdownTimer)
      countdownTimer = null
      countdown.value = 0
    }
  }, 1000)
}

const goHome = () => uni.switchTab({ url: '/pages/index/index' })
const goLogin = () => uni.redirectTo({ url: '/pages/public/login' })
</script>

<style lang="scss">
page { min-height: 100%; background: #f5f5f5; }
</style>

<style lang="scss" scoped>
.auth-page { min-height: 100vh; color: #262626; background: #f5f5f5; }
.auth-header { box-sizing: border-box; display: flex; align-items: center; width: min(1200px, calc(100% - 48px)); height: 88px; margin: 0 auto; }
.brand-lockup { display: flex; align-items: center; gap: 10px; margin: 0; padding: 0; color: inherit; background: transparent; border: 0; }
.brand-lockup::after, .header-help::after, .password-toggle::after, .text-link::after { border: 0; }
.brand-mark { display: grid; place-items: center; width: 44px; height: 44px; color: #fff; background: #c81623; border-radius: 3px; font-size: 26px; font-weight: 800; }
.brand-copy { display: flex; flex-direction: column; align-items: flex-start; }
.brand-name { color: #c81623; font-size: 27px; line-height: 28px; font-weight: 800; }
.brand-caption { color: #858585; font-size: 11px; line-height: 16px; }
.header-divider { width: 1px; height: 32px; margin: 0 20px; background: #d8d8d8; }
.header-title { font-size: 20px; color: #333; }
.header-help { margin: 0 0 0 auto; padding: 8px 0; color: #c81623; background: transparent; border: 0; font-size: 14px; }
.auth-main { min-height: 650px; padding: 42px 24px 56px; background: #fff; border-top: 1px solid #e7e7e7; border-bottom: 1px solid #e3e3e3; }
.auth-shell { display: grid; grid-template-columns: minmax(0, 1fr) 460px; gap: 72px; align-items: center; width: min(1080px, 100%); margin: 0 auto; }
.auth-benefits { max-width: 520px; padding: 20px 0; }
.benefit-kicker { display: block; margin-bottom: 14px; color: #c81623; font-size: 13px; font-weight: 700; }
.benefit-title { display: block; color: #202124; font-size: 34px; line-height: 1.35; font-weight: 700; }
.benefit-description { display: block; margin-top: 18px; color: #6d7178; font-size: 16px; line-height: 1.8; }
.benefit-list { margin-top: 34px; }
.benefit-item { display: flex; gap: 14px; align-items: flex-start; margin-top: 22px; }
.step-index { display: grid; place-items: center; flex: 0 0 26px; width: 26px; height: 26px; color: #fff; background: #41464d; border-radius: 50%; font-size: 13px; font-weight: 700; }
.benefit-item > view { display: flex; flex-direction: column; }
.benefit-name { color: #2b2d31; font-size: 16px; line-height: 24px; font-weight: 600; }
.benefit-note { margin-top: 3px; color: #7b7f85; font-size: 13px; line-height: 20px; }
.auth-card { box-sizing: border-box; width: 460px; padding: 30px 34px 26px; background: #fff; border: 1px solid #dedede; border-radius: 6px; box-shadow: 0 10px 28px rgba(34, 34, 34, 0.08); }
.card-heading { margin-bottom: 22px; }
.card-title { display: block; color: #222; font-size: 24px; line-height: 34px; font-weight: 700; }
.card-subtitle { display: block; margin-top: 5px; color: #888; font-size: 13px; }
.form-field { margin-top: 16px; }
.field-label { display: block; margin-bottom: 7px; color: #3b3d40; font-size: 14px; font-weight: 600; }
.field-hint { display: block; margin-top: 5px; color: #9a9a9a; font-size: 11px; }
.input-frame { box-sizing: border-box; display: flex; align-items: center; height: 44px; padding: 0 12px; background: #fff; border: 1px solid #cfd2d6; border-radius: 3px; }
.input-frame:focus-within { border-color: #c81623; box-shadow: 0 0 0 2px rgba(200, 22, 35, 0.08); }
.input-frame input { flex: 1; width: 100%; height: 42px; color: #222; font-size: 15px; }
.password-frame input { min-width: 0; }
.password-toggle { flex: 0 0 auto; height: 30px; margin: 0 0 0 8px; padding: 0 2px; color: #666; background: transparent; border: 0; font-size: 13px; line-height: 30px; }
.auth-code-row { display: grid; grid-template-columns: minmax(0, 1fr) 126px; gap: 10px; }
.code-input { min-width: 0; }
.get-code-btn { width: 126px; height: 44px; margin: 0; padding: 0 8px; color: #c81623; background: #fff; border: 1px solid #c81623; border-radius: 3px; font-size: 13px; line-height: 42px; }
.get-code-btn::after, .confirm-btn::after { border: 0; }
.get-code-btn[disabled] { color: #999; background: #f5f5f5; border-color: #d5d5d5; }
.sms-status { display: flex; align-items: center; gap: 7px; min-height: 24px; margin-top: 7px; color: #16794a; font-size: 12px; line-height: 20px; }
.status-mark { font-weight: 700; }
.confirm-btn { width: 100%; height: 46px; margin-top: 25px; color: #fff; background: #c81623; border: 0; border-radius: 3px; font-size: 16px; line-height: 46px; font-weight: 600; }
.confirm-btn[disabled] { color: #fff; background: #d97c83; }
.confirm-btn.secondary { color: #c81623; background: #fff; border: 1px solid #c81623; }
.agreement { margin-top: 12px; color: #929292; font-size: 11px; line-height: 18px; text-align: center; }
.card-actions { display: flex; justify-content: center; align-items: center; gap: 4px; margin-top: 16px; color: #777; font-size: 13px; }
.text-link { margin: 0; padding: 2px 0; color: #666; background: transparent; border: 0; font-size: 13px; line-height: 24px; }
.text-link.strong { color: #c81623; }
.experience-card { text-align: center; }
.experience-card .card-heading { text-align: left; }
.experience-qr { width: 230px; height: 230px; margin: 8px auto 14px; border: 1px solid #ececec; }
.experience-help { display: flex; flex-direction: column; color: #73777c; font-size: 13px; line-height: 23px; }
.auth-footer { display: flex; justify-content: space-between; width: min(1080px, calc(100% - 48px)); margin: 0 auto; padding: 24px 0 40px; color: #929292; font-size: 12px; }

@media screen and (max-width: 767px) {
  .auth-header { width: calc(100% - 32px); height: 72px; }
  .brand-mark { width: 38px; height: 38px; font-size: 22px; }
  .brand-name { font-size: 23px; line-height: 24px; }
  .header-divider, .header-title { display: none; }
  .header-help { font-size: 12px; }
  .auth-main { min-height: auto; padding: 22px 16px 36px; }
  .auth-shell { display: block; }
  .auth-benefits { padding: 0 2px 22px; }
  .benefit-kicker, .benefit-description, .benefit-list { display: none; }
  .benefit-title { font-size: 23px; line-height: 1.45; }
  .auth-card { width: 100%; padding: 26px 20px 24px; box-shadow: none; }
  .card-title { font-size: 22px; }
  .auth-code-row { grid-template-columns: minmax(0, 1fr) 112px; gap: 8px; }
  .get-code-btn { width: 112px; font-size: 12px; }
  .experience-qr { width: 210px; height: 210px; }
  .auth-footer { display: block; width: calc(100% - 32px); padding: 20px 0 30px; text-align: center; }
  .auth-footer text { display: block; margin-top: 6px; }
}
</style>
