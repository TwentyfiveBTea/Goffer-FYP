<script setup>
import InterviewMonitor from './InterviewMonitor.vue'
import { useInterviewSession } from '@/composables/useInterviewSession'
import MarkdownMessage from '@/components/MarkdownMessage.vue'
import TrackPicker from '@/components/TrackPicker.vue'
import VoiceControls from '@/components/VoiceControls.vue'
import { ref, onMounted, nextTick, watch } from 'vue'
import originalSrc from '@/assets/send.png'
import hoverSrc from '@/assets/send-active.png'
import { useSpeech } from '@/composables/useSpeech'
import { useVoiceChatRecognition } from '@/composables/useVoiceChatRecognition'
import normalVoiceSrc from '@/assets/voice.png'
import activeVoiceSrc from '@/assets/voice-active.png'
import { ElMessage } from 'element-plus'
import { useChatStore } from '@/stores/modules/chat'
import router from '@/router'
import { streamGofferInterview } from '@/utils/sseService'
import { InterviewMode, InteractionMode } from '@/apis/chat'
import { runAppendInterviewScoreDetailIfNeeded } from '@/utils/interviewScoreDetail'
import { formatAiMessageText } from '@/utils/formatAiDisplay'
import { splitLastAiBubbleAfterMockInterviewStream } from '@/utils/interviewReviewDisplay'

const chatStore = useChatStore()
const { session, ensureSession, monitor, remember, forget } = useInterviewSession(InterviewMode.BACKEND)
const sendIcon = ref(null)
const currentSrc = ref(originalSrc)
const voiceSrc = ref(normalVoiceSrc)
const isActive = ref(false)
const { inputValue } = useSpeech()
const tableRef = ref(null)
const currentTab = ref(null)

/**
 * 语音面试（Java 后端模拟面试）
 * - 后端 SSE：面试官问题 → 写入 javaTalkingList 中 role=ai（模板左侧 .ai-talking），文案由 setStreamingAiTextJava 更新；audioData 在 composable 内播放。
 * - 用户 ASR / 候选人侧 → role=user（右侧 .user-talking），不写入输入框（已取消 liveTranscript → inputValue）。
 * - 文字发送仍走输入框 + 流式，与语音列表共用 javaTalkingList。
 * 流程：create-session → voice-stream（WAV）；见 useVoiceChatRecognition + splitVoiceStreamRow。
 */
const showListeningOverlay = ref(false)

/**
 * voiceSegUserEmitted：当前是否已在「本轮用户发言」里创建过气泡；同一句 ASR 可能跨多个 WAV/voice-stream，不应在每次 segment-start 清空。
 * 勿在收到 AI 文案时置 false：否则后端先回 ASR 碎片再流式 AI 时，下一片用户转写会误开第二条用户气泡（一句话拆两段）。
 * voiceSegFirstAi：下一轮面试官流式是否需新开气泡；勿在 segment-start 置 true（每段 WAV 都会触发 → 同一句 AI 重复多气泡）。
 * afterInterviewerTurn：面试官（含 TTS）已在本轮回应后，下一条用户转写应新开气泡；替代「静音后自动暂停再 reset」。
 */
let voiceSegUserEmitted = false
let voiceSegFirstAi = true
/** 开场为 true，首条用户气泡可插入；面试官输出后置 true，下一轮用户再 append */
let afterInterviewerTurn = true

function resetVoiceSegmentFlags() {
  voiceSegUserEmitted = false
  voiceSegFirstAi = true
  afterInterviewerTurn = true
}

function handleJavaVoiceStream(evt) {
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
      chatStore.appendJavaVoiceUserMessage(u)
      voiceSegUserEmitted = true
    } else {
      chatStore.updateLastJavaVoiceUserMessage(u)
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
        chatStore.beginStreamingAiJava()
        voiceSegFirstAi = false
      }
      chatStore.setStreamingAiTextJava(full)
      void runAppendInterviewScoreDetailIfNeeded({
        aiText: full,
        getSessionId: () => chatStore.interviewSessionId || chatStore.currentSessionId,
        appendAi: (text) => {
          afterInterviewerTurn = true
          voiceSegFirstAi = true
          chatStore.beginStreamingAiJava()
          voiceSegFirstAi = false
          chatStore.setStreamingAiTextJava(text)
          scrollToBottom()
        },
      })
    } else if (evt.audioOnly) {
      afterInterviewerTurn = true
      /* 仅有 TTS：不插空气泡；voiceSegFirstAi 保持 true，便于同一段 SSE 稍后若出现文案再 beginStreaming */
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
  onVoiceStreamMessage: handleJavaVoiceStream,
  autoPauseAfterUtterance: false,
})

/** 无文案不渲染气泡（纯音频 TTS 或占位空串） */
function isJavaTalkMessageVisible(msg) {
  return String(msg?.text ?? '').trim().length > 0
}
function javaRowHasVisibleMessages(row) {
  const msgs = row?.messages
  if (!msgs?.length) return false
  return msgs.some(isJavaTalkMessageVisible)
}



/** 【修改】点击麦克风：预创建会话 → 拿到 sessionId → 再 startVoice（上传走 voice-stream） */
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
    await startVoice({ sessionId, mode: InterviewMode.BACKEND })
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

// // 【原代码】仅 addMessage，未接流式
// const sendMessage = async () => {
//   currentTab.value = 'java'
//   chatStore.addMessage(inputValueRef, currentTab)
//   await scrollToBottom()
// }

// 【修改】面试流式，mode=1 后端面试
const sendMessage = async () => {
  currentTab.value = 'aigo'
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
  chatStore.beginStreamingAiJava()
  let full = ''
  let syncedSid = false
  try {
    await streamGofferInterview({
      sessionId: session.value,
      message: text,
      mode: InterviewMode.BACKEND,
      interactionMode: InteractionMode.TEXT,
      onChunk: ({ content, sessionId }) => {
        if (!syncedSid && sessionId) {
          chatStore.syncHtmlJavaSessionIdFromBackend(sessionId)
          syncedSid = true
        }
        full += content || ''
        chatStore.setStreamingAiTextJava(full)
        void runAppendInterviewScoreDetailIfNeeded({
          aiText: full,
          getSessionId: () => chatStore.interviewSessionId || chatStore.currentSessionId,
          appendAi: (text) => {
            chatStore.beginStreamingAiJava()
            chatStore.setStreamingAiTextJava(text)
            scrollToBottom()
          },
        })
        scrollToBottom()
      },
    })
    splitLastAiBubbleAfterMockInterviewStream(chatStore, 'aigo', full)
    await scrollToBottom()
    void runAppendInterviewScoreDetailIfNeeded({
      aiText: full,
      getSessionId: () => chatStore.interviewSessionId || chatStore.currentSessionId,
      appendAi: (text) => {
        chatStore.beginStreamingAiJava()
        chatStore.setStreamingAiTextJava(text)
        scrollToBottom()
      },
    })
    if (!full.trim()) {
      chatStore.removeTrailingEmptyAiJava()
    }
    await scrollToBottom()
  } catch (err) {
    console.error('算法与数据结构模拟面试流式接口失败:', err)
    chatStore.removeTrailingEmptyAiJava()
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
//跳转到前端模拟面试
const selectHtml = () => {
  router.push('/aigo-mock')
}
const selectJava = () => {
  router.push('/llm-mock')
}
onMounted(() => {
  chatStore.resetLLMMockInterviewOnEnter()
})

watch(
  chatStore.javaTalkingList,
  async () => {
    await scrollToBottom()
  },
  { deep: true },
)

/* 原：语音转写写入输入框；现改为 handleJavaVoiceStream → javaTalkingList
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
        <h1>算法与数据结构模拟面试</h1>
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
        :data="chatStore.AIgoTalkingList"
        row-key="id"
        class="talking-table"
        ref="tableRef"
      >
        <el-table-column>
          <template #default="{ row }">
            <div class="talkingArea" v-if="javaRowHasVisibleMessages(row)">
              <template v-for="(msg, idx) in row.messages" :key="idx">
                <div v-if="isJavaTalkMessageVisible(msg)" class="talk-row" :class="msg.role">
                  <div class="ai-talking" v-if="msg.role === 'ai'">
                    <div class="talking-icon"><img src="@/assets/sideBar-logoimg.jpg" /></div>
                    <span class="talking-name">{{ msg.talkingName || 'AI面试官' }}</span>
                    <div class="content">
                      <MarkdownMessage :text="formatAiMessageText(msg.text)" />
                    </div>
                  </div>
                  <div class="user-talking" v-if="msg.role === 'user'">
                    <div class="talking-icon"><img src="@/assets/user.png" /></div>
                    <span class="talking-name">{{ msg.talkingName || row.talkingName }}</span>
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
          @select="$event === '/llm-mock' ? selectJava() : selectHtml()"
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
        <button class="bt-send" aria-label="发送" type="button" @click="handleClick">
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
