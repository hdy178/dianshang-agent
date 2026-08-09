<script setup lang="ts">
defineProps<{ title: string | null, loading: boolean }>()
</script>

<template>
  <header class="conversation-header">
    <div>
      <span class="eyebrow">当前会话</span>
      <h1>{{ loading ? '加载会话…' : (title || '智能导购') }}</h1>
    </div>
    <span class="owner-status">已按当前登录会员隔离</span>
  </header>
</template>
