<script setup>
import { useUserStore } from '@/stores/modules/user'
import InterviewMonitor from './InterviewMonitor.vue'
import { useInterviewSession } from '@/composables/useInterviewSession'
import MarkdownMessage from '@/components/MarkdownMessage.vue'
import TrackPicker from '@/components/TrackPicker.vue'
import VoiceControls from '@/components/VoiceControls.vue'
import hoverSrc from '@/assets/send-active.png'
import originalSrc from '@/assets/send.png'
import activeVoiceSrc from '@/assets/voice-active.png'
import normalVoiceSrc from '@/assets/voice.png'
import { useSpeech } from '@/composables/useSpeech'
import { useVoiceChatRecognition } from '@/composables/useVoiceChatRecognition'
import router from '@/router'
import { useChatStore } from '@/stores/modules/chat'
import { ElMessage } from 'element-plus'
import { nextTick, onMounted, ref, watch } from 'vue'
//  面试对话流式 POST /goffer/interview（普通对话仍用 MockInterview 页的 streamGofferChat）
import { InteractionMode, InterviewMode } from '@/apis/chat'
import { formatAiMessageText } from '@/utils/formatAiDisplay'
import { splitLastAiBubbleAfterMockInterviewStream } from '@/utils/interviewReviewDisplay'
import { runAppendInterviewScoreDetailIfNeeded } from '@/utils/interviewScoreDetail'
import { streamGofferInterview } from '@/utils/sseService'

const userStore = useUserStore()
const chatStore = useChatStore()
const { session, ensureSession, monitor, remember, forget } = useInterviewSession(InterviewMode.FRONTEND)
const sendIcon = ref(null)
const currentSrc = ref(originalSrc)
const voiceSrc = ref(normalVoiceSrc)
const isActive = ref(false)
const { inputValue } = useSpeech()
const tableRef = ref(null)
const currentTab = ref(null)
/* ---------- 原语音输入：浏览器语音识别 startRecognition / stopRecognition，本地 isListening ----------
const isListening = ref(false)
const { startRecognition, stopRecognition, inputValue } = useSpeech()
//语音输入
const gotoVoiceRecognition = () => {
  if (!isListening.value) {
    startRecognition()
    voiceSrc.value = activeVoiceSrc
    console.log('语音识别已启动')
    isListening.value = true
    ElMessage.success('正在录音...')
  } else {
    stopRecognition()
    voiceSrc.value = normalVoiceSrc
    console.log('语音识别已停止')
    isListening.value = false
    ElMessage.primary('停止录音')
  }
}
---------- 原代码结束 ---------- */

/**
 * 语音面试（前端赛道）：create-session → voice-stream（WAV）；文案写入 htmlTalkingList，不写入输入框。
 * 与 LLMMock 相同：跨多段 WAV 合并同一条用户气泡、有文案再插 AI 气泡、无文案不渲染。
 */
const showListeningOverlay = ref(false)

let voiceSegUserEmitted = false
/** 下一条面试官文案是否需新开气泡；勿在 segment-start 置 true（每段 WAV 都会触发，会导致同一句回复插多条 AI） */
let voiceSegFirstAi = true
let afterInterviewerTurn = true

function resetVoiceSegmentFlags() {
  voiceSegUserEmitted = false
  voiceSegFirstAi = true
  afterInterviewerTurn = true
}

function handleHtmlVoiceStream(evt) {
  if (evt.type === 'segment-start') {
    return
  }
  if (evt.type === 'session' && evt.sessionId) {
    chatStore.syncHtmlJavaSessionIdFromBackend(evt.sessionId)
    return
  }
  if (evt.type === 'user') {
    const u = String(evt.accumulated ?? '').trim()
    if (!u) return
    if (afterInterviewerTurn) {
      voiceSegUserEmitted = false
      afterInterviewerTurn = false
    }
    if (!voiceSegUserEmitted) {
      chatStore.appendHtmlVoiceUserMessage(u)
      voiceSegUserEmitted = true
    } else {
      chatStore.updateLastHtmlVoiceUserMessage(u)
    }
    voiceSegFirstAi = true
    scrollToBottom()
    return
  }
  if (evt.type === 'ai') {
    const full = evt.accumulated ?? ''
    const hasText = String(full).trim().length > 0
    if (hasText) {
      afterInterviewerTurn = true
      if (voiceSegFirstAi) {
        chatStore.beginStreamingAiHtml()
        voiceSegFirstAi = false
      }
      chatStore.setStreamingAiTextHtml(full)
      void runAppendInterviewScoreDetailIfNeeded({
        aiText: full,
        getSessionId: () => chatStore.interviewSessionId || chatStore.currentSessionId,
        appendAi: (text) => {
          afterInterviewerTurn = true
          voiceSegFirstAi = true
          chatStore.beginStreamingAiHtml()
          voiceSegFirstAi = false
          chatStore.setStreamingAiTextHtml(text)
          scrollToBottom()
        },
      })
    } else if (evt.audioOnly) {
      afterInterviewerTurn = true
      /* 仅有 TTS，不插空气泡 */
    }
    scrollToBottom()
  }
}

const {
  isListening,
  isPaused,
  start: startVoice,
  stop: stopVoice,
  togglePauseResume,
} = useVoiceChatRecognition({
  onVoiceStreamMessage: handleHtmlVoiceStream,
  autoPauseAfterUtterance: false,
})

function isHtmlTalkMessageVisible(msg) {
  return String(msg?.text ?? '').trim().length > 0
}
function htmlRowHasVisibleMessages(row) {
  const msgs = row?.messages
  if (!msgs?.length) return false
  return msgs.some(isHtmlTalkMessageVisible)
}

async function gotoVoiceRecognition() {
  if (showListeningOverlay.value) {
    ElMessage.info('请使用下方「退出」结束当前语音面试')
    return
  }
  showListeningOverlay.value = true
  voiceSrc.value = activeVoiceSrc
  resetVoiceSegmentFlags()
  try {
    const sessionId = await ensureSession()
    await startVoice({ sessionId, mode: InterviewMode.FRONTEND })
  } catch (e) {
    console.error('[LLMMock] 语音面试预创建或开始录音失败', e)
    showListeningOverlay.value = false
    voiceSrc.value = normalVoiceSrc
    ElMessage.error(e?.message || '无法开始语音面试')
  }
}

function onExitVoiceInterview() {
  monitor.value?.disconnect()
  stopVoice()
  resetVoiceSegmentFlags()
  showListeningOverlay.value = false
  voiceSrc.value = normalVoiceSrc
}

function onPauseOrResumeVoice() {
  togglePauseResume()
}

// 表格滚到底部
async function scrollToBottom() {
  if (!tableRef.value) return
  // 等待 DOM 更新
  nextTick(() => {
    tableRef.value?.scrollTo({ top: 99999 })
  })
}
//点击发送消息实现追加内容并且滚到条置于底部
const inputValueRef = inputValue

//  同一套 addMessage 归档会话后，调用面试接口 streamGofferInterview，mode=2 前端面试，流式拼接 content
const sending = ref(false)
const sendMessage = async () => {
  if (sending.value) return
  sending.value = true
  try {
    await sendTurn()
  } finally {
    sending.value = false
  }
}

const sendTurn = async () => {
  currentTab.value = 'llm'
  const text = inputValueRef.value?.trim()
  if (!text) return
  try {
    await ensureSession()
  } catch {
    ElMessage.error('面试会话暂不可用，请重试')
    return
  }
  resetVoiceSegmentFlags()
  chatStore.addMessage(inputValueRef, currentTab)
  await scrollToBottom()
  chatStore.beginStreamingAiHtml()
  let full = ''
  let syncedSid = false
  try {
    await streamGofferInterview({
      sessionId: session.value,
      message: text,
      mode: InterviewMode.FRONTEND,
      interactionMode: InteractionMode.TEXT,
      onChunk: ({ content, sessionId }) => {
        if (!syncedSid && sessionId) {
          chatStore.syncHtmlJavaSessionIdFromBackend(sessionId)
          syncedSid = true
        }
        full += content || ''
        chatStore.setStreamingAiTextHtml(full)
        void runAppendInterviewScoreDetailIfNeeded({
          aiText: full,
          getSessionId: () => chatStore.interviewSessionId || chatStore.currentSessionId,
          appendAi: (text) => {
            chatStore.beginStreamingAiHtml()
            chatStore.setStreamingAiTextHtml(text)
            scrollToBottom()
          },
        })
        scrollToBottom()
      },
    })
    splitLastAiBubbleAfterMockInterviewStream(chatStore, 'llm', full)
    await scrollToBottom()
    void runAppendInterviewScoreDetailIfNeeded({
      aiText: full,
      getSessionId: () => chatStore.interviewSessionId || chatStore.currentSessionId,
      appendAi: (text) => {
        chatStore.beginStreamingAiHtml()
        chatStore.setStreamingAiTextHtml(text)
        scrollToBottom()
      },
    })
    if (!full.trim()) {
      chatStore.removeTrailingEmptyAiHtml()
    }
    await scrollToBottom()
  } catch (err) {
    console.error('前端开发模拟面试流式接口失败:', err)
    chatStore.removeTrailingEmptyAiHtml()
    ElMessage.error(err?.message || '对话请求失败')
  }
}
const handleClick = () => {
  sendMessage()
}
// 输入框的边框效果
function gotoClickInput() {
  isActive.value = true
  setTimeout(() => {
    isActive.value = false
  }, 2000)
}
onMounted(() => {
  chatStore.resetLLMMockInterviewOnEnter()
})

watch(
  () => chatStore.LLMTalkingList,
  async () => {
    await scrollToBottom()
  },
  { deep: true },
)

/* 原：语音转写写入输入框；现改为 handleHtmlVoiceStream → htmlTalkingList
watch(
  liveTranscript,
  (v) => {
    if (typeof v === 'string' && v.trim() !== '') inputValue.value = v
  },
  { flush: 'sync' },
)
*/
</script>
<template>
  <div class="conversation">
    <div class="conversation-body">
      <div class="conversation-head">
        <h1>前端开发模拟面试</h1>
      </div>
      <InterviewMonitor
        ref="monitor"
        :session="session"
        :ensure-session="ensureSession"
        @connected="remember"
        @ended="forget"
      />
      <el-table
        :show-header="false"
        height="100%"
        :data="chatStore.LLMTalkingList"
        row-key="id"
        class="talking-table"
        ref="tableRef"
      >
        <el-table-column>
          <template #default="{ row }">
            <div class="talkingArea" v-if="htmlRowHasVisibleMessages(row)">
              <template v-for="(msg, idx) in row.messages" :key="idx">
                <div v-if="isHtmlTalkMessageVisible(msg)" class="talk-row" :class="msg.role">
                  <div class="ai-talking" v-if="msg.role === 'ai'">
                    <div class="talking-icon"><img src="@/assets/sideBar-logoimg.jpg" /></div>
                    <span class="talking-name">{{ msg.talkingName || 'AI面试官' }}</span>
                    <div class="content">
                      <MarkdownMessage :text="formatAiMessageText(msg.text)" />
                    </div>
                  </div>
                  <div class="user-talking" v-if="msg.role === 'user'">
                    <div class="talking-icon"><img src="@/assets/user.png" /></div>
                    <span class="talking-name">{{ userStore.displayName }}</span>
                    <div class="content">
                      <p>
                        {{ msg.text }}
                      </p>
                    </div>
                  </div>
                </div>
              </template>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </div>
    <div class="sendMessage">
      <div class="direction" v-show="!showListeningOverlay">
        <TrackPicker
          :selected="$route.path"
          @select="router.push($event)"
        />
      </div>
      <div
        v-show="!showListeningOverlay"
        class="chat-input-wrap"
        :class="{ 'active-border': isActive }"
        @click="gotoClickInput"
      >
        <textarea
          aria-label="输入消息"
          v-model="inputValue"
          class="chat-input"
          placeholder="输入你的回答…"
          @keydown.enter.prevent="sendMessage()"
        ></textarea>
        <button
          type="button"
          class="bt-voice"
          @click.stop="gotoVoiceRecognition"
          :class="{ active: isListening }"
          :title="isListening ? '语音面试中' : '语音面试（上传音频）'"
        >
          <img :src="voiceSrc" alt="" />
        </button>
        <button class="bt-send" :disabled="sending" aria-label="发送" type="button" @click="handleClick">
          <img
            ref="sendIcon"
            :src="currentSrc"
            @mouseover="currentSrc = hoverSrc"
            @mouseout="currentSrc = originalSrc"
          />
        </button>
      </div>
    </div>
    <VoiceControls
      v-show="showListeningOverlay"
      :paused="isPaused"
      @exit="onExitVoiceInterview"
      @toggle="onPauseOrResumeVoice"
    />
    <p class="disclaimer">AI 可能会产生误差，请核实重要信息。</p>
  </div>
</template>
