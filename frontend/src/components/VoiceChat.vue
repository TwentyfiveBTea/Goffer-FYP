<script setup>
import InfinityRibbon from '@/components/InfinityRibbon.vue'
import VoiceControls from '@/components/VoiceControls.vue'
import { ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import normalVoiceSrc from '@/assets/voice.png'
import activeVoiceSrc from '@/assets/voice-active.png'
import { useSpeech } from '@/composables/useSpeech'
import { useVoiceChatRecognition } from '@/composables/useVoiceChatRecognition'
import { ElMessage } from 'element-plus'
import { InterviewMode, createVoiceInterviewSession } from '@/apis/chat'

const route = useRoute()
const voiceSrc = ref(normalVoiceSrc)
const showListeningOverlay = ref(false)

/** 与模拟面试页输入条一致：语音识别/接口返回的文案写入此框 */
const { inputValue } = useSpeech()

const {
  isPaused,
  liveTranscript,
  start: startVoice,
  stop: stopVoice,
  togglePauseResume,
} = useVoiceChatRecognition()

watch(
  liveTranscript,
  (v) => {
    if (typeof v === 'string' && v.trim() !== '') inputValue.value = v
  },
  { flush: 'sync' },
)

/**
 * 语音面试：预创建会话 → voice-stream（与模拟面试页一致，无需先打字）
 * - mode：路由 query `?mode=1|2`（1 后端 / 2 前端），缺省为后端
 */
async function gotoVoiceRecognition() {
  if (showListeningOverlay.value) {
    ElMessage.info('请先点「退出」结束当前语音面试')
    return
  }
  const modeRaw = Number(route.query.mode)
  const mode = modeRaw === InterviewMode.FRONTEND ? InterviewMode.FRONTEND : InterviewMode.BACKEND
  showListeningOverlay.value = true
  voiceSrc.value = activeVoiceSrc
  try {
    const sessionId = await createVoiceInterviewSession(mode)
    await startVoice({ sessionId, mode })
  } catch (e) {
    console.error('[VoiceChat] 语音面试开始失败', e)
    showListeningOverlay.value = false
    voiceSrc.value = normalVoiceSrc
    ElMessage.error(e?.message || '无法开始语音面试')
  }
}
// 退出
function onExitListening() {
  stopVoice()
  showListeningOverlay.value = false
  voiceSrc.value = normalVoiceSrc
}
// 暂停
function onPauseOrResume() {
  togglePauseResume()
}
</script>

<template>
  <div class="voice-chat-page">
    <RouterLink to="/" class="brand"
      ><img src="@/assets/sideBar-logoimg.jpg" alt="" />Goffer</RouterLink
    >
    <InfinityRibbon />
    <h1>语音面试</h1>
    <div class="vc-input-strip">
      <textarea v-model="inputValue" class="vc-input-field" placeholder="或输入偏好..." rows="2" />
    </div>

    <div class="vc-toolbar" v-show="!showListeningOverlay">
      <button class="action-primary" type="button" @click="gotoVoiceRecognition">
        <img
          :src="voiceSrc"
          alt="语音输入"
          @mouseenter="
            () => {
              if (!showListeningOverlay) voiceSrc = activeVoiceSrc
            }
          "
          @mouseleave="
            () => {
              if (!showListeningOverlay) voiceSrc = normalVoiceSrc
            }
          "
        />
        开始语音面试
      </button>
    </div>

    <VoiceControls
      v-show="showListeningOverlay"
      :paused="isPaused"
      @exit="onExitListening"
      @toggle="onPauseOrResume"
    />
  </div>
</template>
<style scoped>
.voice-chat-page {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 24px;
  min-height: 100dvh;
  padding: 92px 5vw 55px;
}
.brand {
  position: absolute;
  top: 26px;
  left: 5%;
}
.ribbon {
  max-width: 360px;
}
.vc-input-strip {
  width: min(640px, 100%);
}
textarea {
  display: block;
  width: 100%;
  min-height: 105px;
  border-radius: 24px;
  resize: vertical;
  border: 1px solid var(--line);
  background: var(--surface);
  padding: 20px;
  box-shadow: var(--shadow);
}
.action-primary img {
  width: 22px;
  filter: brightness(0) invert(1);
}
</style>
