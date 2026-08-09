<script setup lang="ts">
import { CircleCheckFilled, Clock, WarningFilled } from '@element-plus/icons-vue'
import { computed } from 'vue'
import type { ToolRun } from '../../stores/conversation'

const props = defineProps<{ run: ToolRun }>()
const statusLabel = computed(() => ({ STARTED: '执行中', COMPLETED: '已完成', FAILED: '失败' })[props.run.status])
const eventTime = computed(() => props.run.completedAt ?? props.run.occurredAt)

function formatEventTime(value: string) {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit',
    hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false,
  }).formatToParts(new Date(value))
  const byType = Object.fromEntries(parts.map(part => [part.type, part.value]))
  return `${byType.year}-${byType.month}-${byType.day} ${byType.hour}:${byType.minute}:${byType.second}`
}
</script>

<template>
  <li class="tool-run" :class="`is-${run.status.toLowerCase()}`" data-testid="tool-run" :data-tool-call-id="run.toolCallId">
    <span class="tool-run-icon" aria-hidden="true">
      <CircleCheckFilled v-if="run.status === 'COMPLETED'" />
      <WarningFilled v-else-if="run.status === 'FAILED'" />
      <Clock v-else />
    </span>
    <div class="tool-run-body">
      <div class="tool-run-title"><strong>{{ run.toolName }}</strong><span>{{ statusLabel }}</span></div>
      <dl>
        <div><dt>事件时间</dt><dd><time :datetime="eventTime">{{ formatEventTime(eventTime) }}</time></dd></div>
        <div v-if="run.durationMs !== null"><dt>耗时</dt><dd>{{ run.durationMs }} ms</dd></div>
        <div v-if="run.resultCount !== null"><dt>结果</dt><dd>结果 {{ run.resultCount }} 条</dd></div>
        <div v-if="run.errorCode"><dt>错误码</dt><dd><code>{{ run.errorCode }}</code></dd></div>
      </dl>
    </div>
  </li>
</template>
