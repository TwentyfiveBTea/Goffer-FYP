<script setup>
/**
 * 技术赛道选择页：只展示综合赛道首条 AI 引导语 + 大模型和算法入口。
 * 完整聊天记录在首页综合对话与「历史记录 / 面试回顾」中查看。
 */
import TrackPicker from '@/components/TrackPicker.vue'
import InfinityRibbon from '@/components/InfinityRibbon.vue'
import router from '@/router'
import { useChatStore } from '@/stores/modules/chat'
import { computed, ref } from 'vue'

const chatStore = useChatStore()
const selectedTrack = ref('/llm-mock')

/** 仅首屏引导语，不随 talkingList 后续轮次变化 */
const GENERAL_GREETING_FALLBACK =
  '欢迎来到您的模拟面试环节。我已经准备好了。为了定制技术问题，请从下面的选项中选择您喜欢的方向。'

const greetingText = computed(() => {
  const first = chatStore.talkingList[0]?.messages?.[0]
  if (first?.role === 'ai' && String(first.text ?? '').trim()) {
    return String(first.text).trim()
  }
  return GENERAL_GREETING_FALLBACK
})

const selectHtml = () => {
  router.push('/aigo-mock')
}
const selectJava = () => {
  router.push('/llm-mock')
}
</script>

<template>
  <section class="choose">
    <InfinityRibbon />
    <h1>技术赛道选择</h1>
    <p>{{ greetingText }}</p>
    <TrackPicker :selected="selectedTrack" @select="selectedTrack = $event" />
    <button
      class="action-primary"
      @click="selectedTrack === '/llm-mock' ? selectJava() : selectHtml()"
    >
      开始面试
    </button>
  </section>
</template>
<style scoped>
.choose {
  min-height: calc(100dvh - var(--top-height));
  display: flex;
  align-items: center;
  justify-content: center;
  flex-direction: column;
  gap: 22px;
  text-align: center;
  padding: 20px 0 10vh;
}
.ribbon {
  max-width: min(430px, 52vh);
}
h1 {
  font-size: clamp(30px, 4vw, 46px);
}
p {
  color: var(--muted);
  max-width: 490px;
  line-height: 1.8;
}
</style>
