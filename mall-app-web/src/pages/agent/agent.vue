<template>
  <view class="agent-page">
    <!-- H5 reuses the production Agent workbench and the storefront's same-origin token. -->
    <!-- #ifdef H5 -->
    <web-view src="/agent-ui/"></web-view>
    <!-- #endif -->
    <!-- #ifndef H5 -->
    <view class="agent-unavailable">
      <text class="title">智能导购</text>
      <text class="message">当前 Agent 工作台支持商城 H5 页面，请在浏览器中打开商城使用。</text>
      <button type="primary" @click="copyAgentUrl">复制导购地址</button>
    </view>
    <!-- #endif -->
  </view>
</template>

<script setup lang="ts">
const copyAgentUrl = () => {
  // The URL is intentionally same-origin so the storefront token never enters a query string.
  uni.setClipboardData({ data: '/agent-ui/' })
}
</script>

<style scoped lang="scss">
.agent-page, web-view { width: 100%; height: 100vh; }
.agent-unavailable { padding: 80rpx 48rpx; display: flex; flex-direction: column; gap: 32rpx; }
.title { font-size: 44rpx; font-weight: 700; }
.message { color: #687386; line-height: 1.7; }
</style>
