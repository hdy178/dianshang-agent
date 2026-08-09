<script setup lang="ts">
import { computed } from 'vue'
import type { TokenUsage } from '../../api/agent-types'
import type { ToolRun } from '../../stores/conversation'
import ToolRunItem from './ToolRunItem.vue'

const props = withDefaults(defineProps<{ runs: ToolRun[], usage: TokenUsage | null, closable?: boolean }>(), { closable: false })
defineEmits<{ close: [] }>()

const orderedRuns = computed(() => [...props.runs].sort((left, right) =>
  left.occurredAt.localeCompare(right.occurredAt) || left.toolCallId - right.toolCallId,
))
</script>

<template>
  <div class="trace-panel">
    <div class="insight-header">
      <div><span class="eyebrow">执行详情</span><h2>操作审计</h2></div>
      <button v-if="closable" type="button" class="drawer-close" data-testid="close-trace" aria-label="关闭执行详情" @click="$emit('close')">×</button>
    </div>
    <p class="trace-safety-note">这里展示服务端操作审计，不展示模型思维链。</p>
    <ol v-if="orderedRuns.length" class="tool-run-list" aria-label="工具执行轨迹">
      <ToolRunItem v-for="run in orderedRuns" :key="run.toolCallId" :run="run" />
    </ol>
    <div v-else class="trace-empty"><h3>等待 Agent 执行</h3><p>服务端工具事件将在这里按时间顺序呈现。</p></div>
    <section class="token-usage" aria-labelledby="token-usage-title">
      <h3 id="token-usage-title">Token 用量</h3>
      <p v-if="!usage">Token 用量暂无数据</p>
      <dl v-else>
        <div><dt>输入</dt><dd>{{ usage.inputCount }}</dd></div>
        <div><dt>输出</dt><dd>{{ usage.outputCount }}</dd></div>
        <div><dt>总计</dt><dd>{{ usage.totalCount }}</dd></div>
        <div><dt>缓存</dt><dd>{{ usage.cachedCount == null ? '缓存 Token 暂无数据' : usage.cachedCount }}</dd></div>
      </dl>
    </section>
  </div>
</template>
