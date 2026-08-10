<template>
  <view class="container auth-page">
    <view class="auth-header">
      <button class="brand-lockup" aria-label="返回商城首页" @click="goHome">
        <text class="brand-mark">M</text>
        <view class="brand-copy">
          <text class="brand-name">Mall</text>
          <text class="brand-caption">品质生活商城</text>
        </view>
      </button>
      <view class="header-divider"></view>
      <text class="header-title">欢迎登录</text>
      <button class="header-help" @click="goHome">返回商城首页</button>
    </view>

    <view class="auth-main">
      <view class="auth-shell">
        <view class="auth-benefits">
          <text class="benefit-kicker">MALL MEMBER</text>
          <text class="benefit-title">安心选购，便捷管理每一笔订单</text>
          <text class="benefit-description">登录后可同步购物车、查看订单进度，并继续使用 AI 导购完成选品与结算。</text>
          <view class="benefit-list">
            <view class="benefit-item">
              <text class="benefit-icon">✓</text>
              <view><text class="benefit-name">安全登录</text><text class="benefit-note">账号凭证加密传输，密码不会保存在浏览器中</text></view>
            </view>
            <view class="benefit-item">
              <text class="benefit-icon">✓</text>
              <view><text class="benefit-name">购物同步</text><text class="benefit-note">购物车、收货地址与订单状态统一管理</text></view>
            </view>
            <view class="benefit-item">
              <text class="benefit-icon">✓</text>
              <view><text class="benefit-name">智能导购</text><text class="benefit-note">在商城内直接咨询、选购和确认下单</text></view>
            </view>
          </view>
        </view>

        <view class="auth-card">
          <view class="card-heading">
            <text class="card-title">账号登录</text>
            <text class="card-subtitle">使用您的商城账号继续</text>
          </view>
          <view class="form-field">
            <text class="field-label">用户名</text>
            <view class="input-frame">
              <input v-model="username" type="text" placeholder="请输入用户名" :maxlength="64" autocomplete="username" />
            </view>
          </view>
          <view class="form-field">
            <text class="field-label">密码</text>
            <view class="input-frame password-frame">
              <input
                v-model="password"
                placeholder="8-18位不含特殊字符的数字、字母组合"
                :maxlength="72"
                :password="!showPassword"
                autocomplete="current-password"
                @confirm="toLogin"
              />
              <button class="password-toggle" @click="showPassword = !showPassword">
                {{ showPassword ? '隐藏' : '显示' }}
              </button>
            </view>
          </view>
          <button class="confirm-btn" :disabled="logining" @click="toLogin">
            {{ logining ? '正在登录…' : '登录' }}
          </button>
          <view class="card-actions">
            <button class="text-link" @click="toRegist('qrcode')">获取体验账号</button>
            <button class="text-link strong" @click="toRegist('register')">免费注册</button>
          </view>
          <view class="security-note"><text class="security-dot"></text><text>请勿向任何人透露账号密码或短信验证码</text></view>
        </view>
      </view>
    </view>

    <view class="auth-footer"><text>Copyright © Mall 商城</text><text>隐私保护 · 账号安全 · 消费者服务</text></view>
  </view>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { useMemberStore } from '@/stores/member'

const memberStore = useMemberStore()
const username = ref(uni.getStorageSync('username') || '')
const password = ref('')
const showPassword = ref(false)
const logining = ref(false)

const toLogin = async () => {
  if (!username.value.trim() || !password.value) {
    uni.showToast({ title: '请输入用户名和密码', icon: 'none' })
    return
  }
  logining.value = true
  try {
    await memberStore.memberLogin(username.value.trim(), password.value)
    uni.showToast({ title: '登录成功', icon: 'success' })
    uni.switchTab({ url: '/pages/index/index' })
  } catch {
    uni.showToast({ title: '用户名或密码错误', icon: 'none' })
  } finally {
    logining.value = false
  }
}

const goHome = () => uni.switchTab({ url: '/pages/index/index' })
const toRegist = (mode: 'register' | 'qrcode') => {
  uni.navigateTo({ url: `/pages/public/register?mode=${mode}` })
}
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
.header-help { margin: 0 0 0 auto; padding: 8px 0; color: #666; background: transparent; border: 0; font-size: 14px; }
.auth-main { min-height: 570px; padding: 52px 24px; background: #fff; border-top: 1px solid #e7e7e7; border-bottom: 1px solid #e3e3e3; }
.auth-shell { display: grid; grid-template-columns: minmax(0, 1fr) 420px; gap: 88px; align-items: center; width: min(1080px, 100%); margin: 0 auto; }
.auth-benefits { max-width: 540px; padding: 20px 0; }
.benefit-kicker { display: block; margin-bottom: 14px; color: #c81623; font-size: 13px; font-weight: 700; }
.benefit-title { display: block; max-width: 520px; color: #202124; font-size: 34px; line-height: 1.35; font-weight: 700; }
.benefit-description { display: block; max-width: 520px; margin-top: 18px; color: #6d7178; font-size: 16px; line-height: 1.8; }
.benefit-list { margin-top: 34px; }
.benefit-item { display: flex; gap: 14px; align-items: flex-start; margin-top: 22px; }
.benefit-icon { display: grid; place-items: center; flex: 0 0 24px; width: 24px; height: 24px; color: #16794a; background: #e8f5ee; border-radius: 50%; font-size: 14px; font-weight: 700; }
.benefit-item > view { display: flex; flex-direction: column; }
.benefit-name { color: #2b2d31; font-size: 16px; line-height: 24px; font-weight: 600; }
.benefit-note { margin-top: 3px; color: #7b7f85; font-size: 13px; line-height: 20px; }
.auth-card { box-sizing: border-box; width: 420px; padding: 32px 34px 28px; background: #fff; border: 1px solid #dedede; border-radius: 6px; box-shadow: 0 10px 28px rgba(34, 34, 34, 0.08); }
.card-heading { margin-bottom: 26px; }
.card-title { display: block; color: #222; font-size: 24px; line-height: 34px; font-weight: 700; }
.card-subtitle { display: block; margin-top: 5px; color: #888; font-size: 13px; }
.form-field { margin-top: 18px; }
.field-label { display: block; margin-bottom: 8px; color: #3b3d40; font-size: 14px; font-weight: 600; }
.input-frame { box-sizing: border-box; display: flex; align-items: center; height: 46px; padding: 0 13px; background: #fff; border: 1px solid #cfd2d6; border-radius: 3px; }
.input-frame:focus-within { border-color: #c81623; box-shadow: 0 0 0 2px rgba(200, 22, 35, 0.08); }
.input-frame input { flex: 1; width: 100%; height: 44px; color: #222; font-size: 15px; }
.password-frame input { min-width: 0; }
.password-toggle { flex: 0 0 auto; height: 32px; margin: 0 0 0 8px; padding: 0 2px; color: #666; background: transparent; border: 0; font-size: 13px; line-height: 32px; }
.confirm-btn { width: 100%; height: 46px; margin-top: 28px; color: #fff; background: #c81623; border: 0; border-radius: 3px; font-size: 16px; line-height: 46px; font-weight: 600; }
.confirm-btn::after { border: 0; }
.confirm-btn[disabled] { color: #fff; background: #d97c83; }
.card-actions { display: flex; justify-content: space-between; align-items: center; margin-top: 18px; }
.text-link { margin: 0; padding: 2px 0; color: #666; background: transparent; border: 0; font-size: 13px; line-height: 24px; }
.text-link.strong { color: #c81623; }
.security-note { display: flex; align-items: center; gap: 7px; margin-top: 24px; padding-top: 18px; color: #858585; border-top: 1px solid #ededed; font-size: 12px; line-height: 18px; }
.security-dot { width: 7px; height: 7px; background: #16834f; border-radius: 50%; }
.auth-footer { display: flex; justify-content: space-between; width: min(1080px, calc(100% - 48px)); margin: 0 auto; padding: 24px 0 40px; color: #929292; font-size: 12px; }

@media screen and (max-width: 767px) {
  .auth-header { width: calc(100% - 32px); height: 72px; }
  .brand-mark { width: 38px; height: 38px; font-size: 22px; }
  .brand-name { font-size: 23px; line-height: 24px; }
  .header-divider, .header-title, .header-help { display: none; }
  .auth-main { min-height: auto; padding: 24px 16px 36px; }
  .auth-shell { display: block; }
  .auth-benefits { padding: 0 2px 24px; }
  .benefit-kicker, .benefit-description, .benefit-list { display: none; }
  .benefit-title { font-size: 23px; line-height: 1.45; }
  .auth-card { width: 100%; padding: 26px 22px 24px; box-shadow: none; }
  .card-title { font-size: 22px; }
  .auth-footer { display: block; width: calc(100% - 32px); padding: 20px 0 30px; text-align: center; }
  .auth-footer text { display: block; margin-top: 6px; }
}
</style>
