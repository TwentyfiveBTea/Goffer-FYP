<script setup>
import { ref, onMounted, nextTick, watch } from 'vue'
import originalSrc from '@/assets/send.png'
import hoverSrc from '@/assets/send-active.png'
import { useSpeech } from '@/composables/useSpeech'
import { useVoiceChatRecognition } from '@/composables/useVoiceChatRecognition'
import normalVoiceSrc from '@/assets/voice.png'
import activeVoiceSrc from '@/assets/voice-active.png'
import User from '@/components/User.vue'
import { ElMessage } from 'element-plus'
import { useChatStore } from '@/stores/modules/chat'
import router from '@/router'
import { streamGofferInterview } from '@/utils/sseService'
import { InterviewMode, InteractionMode, createVoiceInterviewSession } from '@/apis/chat'
import { runAppendInterviewScoreDetailIfNeeded } from '@/utils/interviewScoreDetail'
import { formatAiMessageText } from '@/utils/formatAiDisplay'
import { splitLastAiBubbleAfterMockInterviewStream } from '@/utils/interviewReviewDisplay'

const chatStore = useChatStore()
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
    const sessionId = await createVoiceInterviewSession(InterviewMode.BACKEND)
    await startVoice({ sessionId, mode: InterviewMode.BACKEND })
  } catch (e) {
    console.error('[LLMMock] 语音面试预创建或开始录音失败', e)
    showListeningOverlay.value = false
    voiceSrc.value = normalVoiceSrc
    ElMessage.error(e?.message || '无法开始语音面试')
  }
}

function onExitVoiceInterview() {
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
  resetVoiceSegmentFlags()
  chatStore.addMessage(inputValueRef, currentTab)
  await scrollToBottom()
  chatStore.beginStreamingAiJava()
  let full = ''
  let syncedSid = false
  try {
    await streamGofferInterview({
      sessionId: chatStore.interviewSessionId,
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
  <div>
    <div class="trackSelection">
      <div class="chatHeader">
        <div class="user">
          <User class="userComponent" />
        </div>
      </div>
      <div class="chatArea">
        <h1>算法与数据结构模拟面试</h1>

        <el-table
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
                      <div class="talking-icon"><img src="/src/assets/ai-talking-logo.png" /></div>
                      <span class="talking-name">{{ msg.talkingName || 'AI面试官' }}</span>
                      <div class="content">
                        <p class="ai-msg-body">
                          {{ formatAiMessageText(msg.text) }}
                        </p>
                      </div>
                    </div>
                    <div class="user-talking" v-if="msg.role === 'user'">
                      <div class="talking-icon"><img src="/src/assets/user.png" /></div>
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
       <div class="direction">
          <button type="button" class="button" @click="selectJava">
            <span>大模型应用开发</span>
          </button>
          <button type="button" class="button" @click="selectHtml">
            <span>算法与数据结构</span>
          </button>
        </div>
        <div class="chat-input-wrap" :class="{ 'active-border': isActive }" @click="gotoClickInput">
          <textarea
            v-model="inputValue"
            class="chat-input"
            placeholder="或输入偏好..."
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
          <button class="bt-send">
            <img
              ref="sendIcon"
              :src="currentSrc"
              @mouseover="currentSrc = hoverSrc"
              @mouseout="currentSrc = originalSrc"
              @click="handleClick"
            />
          </button>
        </div>
      </div>
      <div class="footer">
        <span>AI可能会产生误差,请核实重要信息。</span>
      </div>

      <!-- 语音面试 -->
      <div v-show="showListeningOverlay" class="vc-voice-panel">
        <div class="vc-overlay-inner">
          <div class="vc-listening-pill">
            <span class="vc-mic-wrap" aria-hidden="true">
              <span class="vc-mic-icon">🎤</span>
            </span>
            <span class="vc-pill-text">{{ isPaused ? '已暂停' : '正在聆听...' }}</span>
            <span class="vc-pill-dots" aria-hidden="true">···</span>
          </div>

          <div class="vc-overlay-actions">
            <button type="button" class="vc-round-btn" @click="onExitVoiceInterview">
              <span class="vc-round-circle">
                <span class="vc-round-x">×</span>
              </span>
              <span class="vc-round-label">退出</span>
            </button>
            <button type="button" class="vc-round-btn" @click="onPauseOrResumeVoice">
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
  </div>
</template>
<style lang="less" scoped>
* {
  box-sizing: border-box;
  margin: 0;
  padding: 0;
}

.trackSelection {
  position: relative;
}

.chatHeader {
  width: 100%;
  height: 60px;
}
.user {
  position: relative;
  .userComponent {
    position: absolute;
    right: 50px;
    top: 10px;
    z-index: 100;
  }
}
.chatArea {
  width: 100%;
  height: 350px;
  h1 {
    margin-left: 50px;
  }

  .talking-table {
    display: flex;
    width: 100%;
    height: 300px;
    overflow-y: auto;
    .talkingArea {
      width: 100%;
    }
    .talk-row {
      display: flex;
      width: 100%;
      margin-bottom: 10px;
    }
    .talk-row.ai {
      justify-content: flex-start;
    }
    .talk-row.user {
      justify-content: flex-end;
    }
    .talk-row.user .user-talking {
      width: auto;
      max-width: 100%;
    }
    .ai-talking {
      display: flex;
      width: 100%;
      .talking-icon img {
        margin-top: 10px;
        margin-left: 20px;
        width: 40px;
        height: 40px;
        border-radius: 10px;
      }
      .talking-name {
        margin-left: 20px;
        margin-top: 10px;
      }
      .content {
        padding: 6px 12px;
        margin-top: 40px;
        margin-left: -60px;
        max-width: 600px;
        min-height: 0;
        border-bottom-left-radius: 10px;
        border-bottom-right-radius: 10px;
        border-top-right-radius: 10px;
        background-color: rgba(241, 245, 249);
        p {
          margin: 0;
          line-height: 1.5;
          font-size: 16px;
          color: #000;
        }
        p.ai-msg-body {
          white-space: pre-wrap;
          word-break: break-word;
        }
      }
    }
    .user-talking {
      display: flex;
      flex-direction: row-reverse;
      align-items: flex-start;
      width: 100%;
      .talking-icon img {
        margin-top: 10px;
        margin-right: 20px;
        width: 40px;
        height: 40px;
        border-radius: 10px;
      }
      .talking-name {
        margin-top: 10px;
        margin-left: 20px;
        width: 50px;
        height: 30px;
      }
      .content {
        margin-right: -50px;
        margin-top: 40px;
        width: fit-content;
        max-width: min(600px, 85%);
        min-width: 0;
        min-height: 0;
        box-sizing: border-box;
        word-break: break-word;
        padding: 6px 12px;
        border-bottom-left-radius: 10px;
        border-bottom-right-radius: 10px;
        border-top-left-radius: 10px;
        background-color: rgba(241, 245, 249);
        p {
          margin: 0;
          line-height: 1.5;
          font-size: 16px;
          color: #000;
        }
      }
    }
  }
  .talking-table {
    --el-table-border: none;
    --el-table-bg-color: none;
  }
  ::v-deep(.el-table__inner-wrapper:before) {
    height: 0 !important;
  }
  .talking-table::-webkit-scrollbar {
    background-color: transparent;
  }
}
::v-deep(.el-table--enable-row-hover .el-table__body tr:hover > td) {
  background-color: transparent;
}

::v-deep(.el-table th.el-table__cell:hover) {
  background-color: transparent;
}
.sendMessage {
  width: 100%;
  height: 120px;
  background-color: #fff;
  .direction {
    display: flex;
    width: 100%;
    height: 50px;
    .button {
      display: flex;
      justify-content: center;
      align-items: center;
      position: relative;
      width: 100px;
      height: 40px;
      border: 1px solid gainsboro;
      border-radius: 20px;
      margin-right: 20px;
      background-color: #fff;
      cursor: pointer;

      .htmlimg {
        width: 25px;
        height: 25px;
      }
      .javaimg {
        width: 20px;
        height: 15px;
      }
      span {
        font-size: 12px;
      }
    }
    .button:hover {
      background-color: rgba(241, 245, 249);
    }
  }
  .chat-input-wrap {
    display: flex;
    align-items: center;
    width: 100%;
    height: 50px;
    border: 1px solid gainsboro;
    border-radius: 10px;
    .chat-input {
      margin-left: 20px;
      padding-top: 10px;
      width: 85%;
      height: 40px;
      border: none;
      scrollbar-width: none;
      resize: none;
      font-size: 16px;
    }
    .chat-input:focus {
      outline: none;
    }
    .bt-voice {
      background: none;
      margin-left: 20px;
      border: none;
      cursor: pointer;
      img {
        width: 20px;
        height: 30%;
      }
    }
    .bt-send {
      background: none;
      margin-left: 20px;
      border: none;
      cursor: pointer;
      img {
        width: 20px;
        height: 30%;
      }
    }
  }
  .active-border {
    border: 2px solid rgb(33, 105, 235);
  }
}

.footer {
  display: flex;
  justify-content: center;
  align-items: center;
  width: 100%;
  height: 50px;
  span {
    color: gainsboro;
    font-size: 12px;
  }
}

/* 语音面试：主区域内居中卡片（与 HtmlMock 一致） */
.vc-voice-panel {
  position: absolute;
  left: 50%;
  top: 90%;
  transform: translate(-50%, -50%);
  z-index: 100;
  width: min(320px, calc(100% - 32px));
  max-width: 92vw;
  pointer-events: auto;
  padding: 16px 18px 20px;
  background: rgba(255, 255, 255, 0.98);
  border-radius: 16px;
  box-shadow: 0 12px 40px rgba(0, 0, 0, 0.1);
  border: 1px solid #e5e7eb;
  box-sizing: border-box;
}

.vc-overlay-inner {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 18px;
  width: 100%;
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
