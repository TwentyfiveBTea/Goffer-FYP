<script setup>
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
    <div class="vc-input-strip">
      <textarea v-model="inputValue" class="vc-input-field" placeholder="或输入偏好..." rows="2" />
    </div>

    <div class="vc-toolbar">
      <button class="bt-voice" type="button" @click="gotoVoiceRecognition">
        <img
          :src="voiceSrc"
          alt="语音输入"
          @mouseenter="() => { if (!showListeningOverlay) voiceSrc = activeVoiceSrc }"
          @mouseleave="() => { if (!showListeningOverlay) voiceSrc = normalVoiceSrc }"
        />
      </button>
    </div>

    <div v-show="showListeningOverlay" class="vc-overlay">
      <div class="vc-overlay-inner">
        <div class="vc-listening-pill">
          <span class="vc-mic-wrap" aria-hidden="true">
            <span class="vc-mic-icon">🎤</span>
          </span>
          <span class="vc-pill-text">{{ isPaused ? '已暂停' : '正在聆听...' }}</span>
          <span class="vc-pill-dots" aria-hidden="true">···</span>
        </div>

        <div class="vc-overlay-actions">
          <button type="button" class="vc-round-btn" @click="onExitListening">
            <span class="vc-round-circle">
              <span class="vc-round-x">×</span>
            </span>
            <span class="vc-round-label">退出</span>
          </button>
          <button type="button" class="vc-round-btn" @click="onPauseOrResume">
            <span class="vc-round-circle">
              <span v-if="!isPaused" class="vc-pause-icon" aria-hidden="true" />
              <span v-else class="vc-play-icon">▶</span>
            </span>
            <span class="vc-round-label">{{ isPaused ? '继续' : '暂停' }}</span>
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<style lang="less" scoped>
.voice-chat-page {
  min-height: 100vh;
  background: #fff;
  display: flex;
  flex-direction: column;
  padding-bottom: 100px;
  box-sizing: border-box;
}

.vc-input-strip {
  position: fixed;
  left: 16px;
  right: 16px;
  bottom: 96px;
  z-index: 40;
  box-sizing: border-box;
}
.vc-input-field {
  width: 100%;
  min-height: 48px;
  padding: 10px 14px;
  border: 1px solid #e5e7eb;
  border-radius: 10px;
  font-size: 16px;
  resize: none;
  outline: none;
  box-sizing: border-box;
}
.vc-input-field:focus {
  border-color: rgb(33, 105, 235);
}

.vc-toolbar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 24px;
  display: flex;
  justify-content: center;
  pointer-events: none;
  z-index: 50;
  .bt-voice {
    pointer-events: auto;
  }
}

.bt-voice {
  background: #fff;
  border: 1px solid #e5e7eb;
  border-radius: 50%;
  width: 56px;
  height: 56px;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.08);
  img {
    width: 26px;
    height: 26px;
  }
}

.vc-overlay {
  position: fixed;
  inset: 0;
  background: #f9fafb;
  z-index: 100;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  box-sizing: border-box;
}

.vc-overlay-inner {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 28px;
  max-width: 92vw;
}

.vc-listening-pill {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 18px 10px 10px;
  min-width: 260px;
  max-width: 92vw;
  background: #111827;
  color: #fff;
  border-radius: 999px;
  font-size: 15px;
  font-weight: 500;
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.18);
}

.vc-mic-wrap {
  flex-shrink: 0;
  width: 36px;
  height: 36px;
  border-radius: 50%;
  background: #374151;
  display: flex;
  align-items: center;
  justify-content: center;
}

.vc-mic-icon {
  font-size: 16px;
  line-height: 1;
}

.vc-pill-text {
  flex: 1;
  text-align: center;
  letter-spacing: 0.02em;
}

.vc-pill-dots {
  flex-shrink: 0;
  font-size: 14px;
  letter-spacing: 2px;
  opacity: 0.9;
  padding-right: 4px;
}

.vc-overlay-actions {
  display: flex;
  gap: 56px;
  align-items: flex-start;
}

.vc-round-btn {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  background: transparent;
  border: none;
  cursor: pointer;
  padding: 0;
}

.vc-round-circle {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 56px;
  height: 56px;
  border-radius: 50%;
  background: #e5e7eb;
  color: #4b5563;
}

.vc-round-x {
  font-size: 26px;
  font-weight: 300;
  line-height: 1;
  margin-top: -2px;
}

.vc-pause-icon {
  display: block;
  width: 14px;
  height: 16px;
  border-left: 4px solid #4b5563;
  border-right: 4px solid #4b5563;
  box-sizing: border-box;
}

.vc-play-icon {
  font-size: 18px;
  margin-left: 2px;
}

.vc-round-label {
  font-size: 13px;
  color: #374151;
  font-weight: 500;
}
</style>
