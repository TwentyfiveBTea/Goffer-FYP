<script setup>
import router from '@/router'
import { useRoute } from 'vue-router'
import { ref, computed, watch, nextTick, onMounted, onUnmounted } from 'vue'
import originalSrc from '@/assets/send.png'
import hoverSrc from '@/assets/send-active.png'
import { useSpeech } from '@/composables/useSpeech'
import normalVoiceSrc from '@/assets/voice.png'
import activeVoiceSrc from '@/assets/voice-active.png'
import User from '@/components/User.vue'
import { ArrowLeft } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { useChatStore } from '@/stores/modules/chat'
import { speechToText, textToSpeech } from '@/apis/voice'
import { streamGofferChat } from '@/utils/sseService'

const chatStore = useChatStore()
const route = useRoute()
const sendIcon = ref(null)
const currentSrc = ref(originalSrc)
const voiceSrc = ref(normalVoiceSrc)
const isListening = ref(false)
const isActive = ref(false)
const { startRecognition, stopRecognition, inputValue } = useSpeech()
const tableRef = ref(null)
const currentTab = ref(null)
const autoTTS = ref(false)
const isSpeaking = ref(false)
const asrInputRef = ref(null)
const currentAudio = ref(null)

/** 由路由决定：/home-mock-chat 为综合对话页；/ 为入口卡片页 */
const isChatActive = computed(() => route.path === '/home-mock-chat')

/** store 里首条为种子行，仅含欢迎语 AI；首页对话视图不展示，避免「一进来就有面试官说话」 */
const GENERAL_SEED_ROW_ID = 'tk-001'

const talkingListForHome = computed(() =>
  chatStore.talkingList.filter((row) => row.id !== GENERAL_SEED_ROW_ID),
)

function hasGeneralUserMessage() {
  return chatStore.talkingList.some((row) => row.messages?.some((m) => m.role === 'user'))
}

const gotoVoiceRecognition = () => {
  if (!isListening.value) {
    startRecognition()
    voiceSrc.value = activeVoiceSrc
    isListening.value = true
    ElMessage.success('正在录音...')
  } else {
    stopRecognition()
    voiceSrc.value = normalVoiceSrc
    isListening.value = false
    ElMessage.primary('停止录音')
  }
}

async function scrollToBottom() {
  if (!tableRef.value) return
  nextTick(() => {
    tableRef.value?.scrollTo({ top: 99999 })
  })
}

const inputValueRef = inputValue

const sendMessage = async () => {
  currentTab.value = 'general'
  const text = inputValueRef.value?.trim()
  if (!text) return
  // 先进入对话路由（第一张图），再发消息
  if (route.path !== '/home-mock-chat') {
    await router.push({ name: 'homeAiMockChat' })
    await nextTick()
  }
  chatStore.addMessage(inputValueRef, currentTab)
  await scrollToBottom()
  chatStore.beginStreamingAiGeneral()
  let full = ''
  let syncedSid = false
  try {
    await streamGofferChat({
      sessionId: chatStore.currentSessionId,
      message: text,
      onChunk: ({ content, sessionId }) => {
        if (!syncedSid && sessionId != null && sessionId !== '') {
          chatStore.syncGeneralSessionIdFromBackend(sessionId)
          syncedSid = true
        }
        full += content || ''
        chatStore.setStreamingAiTextGeneral(full)
        scrollToBottom()
      },
    })
    if (!full.trim()) {
      chatStore.removeTrailingEmptyAiGeneral()
    }
    await scrollToBottom()
  } catch (err) {
    console.error('普通对话流式接口失败:', err)
    chatStore.removeTrailingEmptyAiGeneral()
    ElMessage.error(err?.message || '对话请求失败')
  }
}

const handleClick = () => {
  sendMessage()
}

function gotoClickInput() {
  isActive.value = true
  setTimeout(() => {
    isActive.value = false
  }, 2000)
}

function gotomockInterview() {
  router.push('/mock-interview')
}
function gotointerviewReview() {
  router.push('/interview-review')
}

/** 综合对话页返回入口卡片首页（第一张图） */
function goBackToLanding() {
  router.push('/')
}

const triggerAsrUpload = () => {
  asrInputRef.value?.click()
}

const handleAsrFileChange = async (event) => {
  try {
    const file = event.target.files?.[0]
    if (!file) return
    const res = await speechToText(file)
    const recognizedText = res?.data?.data?.text || res?.data?.text || ''
    if (recognizedText) {
      inputValue.value = String(recognizedText)
      ElMessage.success('语音转文本成功')
    } else {
      ElMessage.warning('未识别到文本内容')
    }
  } catch (err) {
    console.error('语音转文本错误:', err)
    ElMessage.error(err?.message || '语音转文本失败')
  } finally {
    event.target.value = ''
  }
}

const latestAiReply = computed(() => {
  const allMessages = talkingListForHome.value.flatMap((item) => item.messages || [])
  for (let i = allMessages.length - 1; i >= 0; i -= 1) {
    if (allMessages[i].role === 'ai' && allMessages[i].text?.trim()) {
      return allMessages[i].text.trim()
    }
  }
  return ''
})

const speakText = async (text) => {
  if (!text?.trim()) return
  try {
    isSpeaking.value = true
    const res = await textToSpeech(text.trim())
    const audioData = res.data.audioData
    if (!audioData || typeof audioData !== 'string') {
      throw new Error('未返回音频数据')
    }
    const base64Part = audioData.includes('base64,') ? audioData.split('base64,')[1] : audioData
    const binary = atob(base64Part.trim())
    const bytes = new Uint8Array(binary.length)
    for (let i = 0; i < binary.length; i += 1) {
      bytes[i] = binary.charCodeAt(i)
    }
    const audioBlob = new Blob([bytes], { type: 'audio/mpeg' })
    const audioUrl = URL.createObjectURL(audioBlob)
    if (currentAudio.value) {
      currentAudio.value.pause()
      currentAudio.value = null
    }
    const audio = new Audio(audioUrl)
    currentAudio.value = audio
    audio.onended = () => {
      isSpeaking.value = false
      URL.revokeObjectURL(audioUrl)
      currentAudio.value = null
    }
    audio.onerror = () => {
      isSpeaking.value = false
      URL.revokeObjectURL(audioUrl)
      currentAudio.value = null
    }
    await audio.play()
  } catch (err) {
    isSpeaking.value = false
    console.error('文本转语音错误:', err)
    ElMessage.error(err?.message || '文本转语音失败')
  }
}

const playLatestAiReply = async () => {
  if (!latestAiReply.value) {
    ElMessage.warning('当前没有可朗读的 AI 回复')
    return
  }
  await speakText(latestAiReply.value)
}

onMounted(() => {
  // 刷新落在 `/` 但已有综合对话时，回到对话路由以匹配「第一张图」
  if (hasGeneralUserMessage() && route.path === '/') {
    router.replace({ name: 'homeAiMockChat' })
  }
})
watch(
  chatStore.talkingList,
  async () => {
    await scrollToBottom()
  },
  { deep: true },
)
watch(
  () => latestAiReply.value,
  async (newText, oldText) => {
    if (!autoTTS.value) return
    if (!newText || newText === oldText) return
    await speakText(newText)
  },
)

onUnmounted(() => {
  if (currentAudio.value) {
    currentAudio.value.pause()
    currentAudio.value = null
  }
})
</script>
<template>
  <div class="home-ai-mock">
    <div v-show="!isChatActive" class="chatHeader">
      <User class="user" />
      <h1>AI模拟面试助手</h1>
      <span>准备好开启你的下一次职业飞跃了吗？</span>
    </div>
    <!-- 未发送消息前：仅展示两张卡片（与下方输入框） -->
    <div v-show="!isChatActive" class="trackSelection">
      <div class="mockInterview" @click="gotomockInterview">
        <img src="/src/assets/interview-img1.jpg" alt="" />
        <h3 class="trackTitle">模拟面试</h3>
        <span>开始一个模拟面试，用于模拟在面试中的问答并接受反馈</span>
      </div>
      <div class="interviewReview" @click="gotointerviewReview">
        <img src="/src/assets/interview-img2.jpg" alt="" />
        <h3 class="trackTitle">面试回顾</h3>
        <span>回顾你所有面试的得分，快速查看不足知识点</span>
      </div>
    </div>

    <!-- 发送消息后：综合对话区占据原卡片区域 -->
    <div v-show="isChatActive" class="home-mock-chat home-mock-chat--replaces-cards">
      <div class="home-mock-chat-head">
        <button type="button" class="home-mock-back" @click="goBackToLanding" aria-label="返回首页">
          <el-icon class="home-mock-back-icon"><ArrowLeft /></el-icon>
        </button>
        <h2 class="home-mock-chat-title">AI模拟面试助手</h2>
      </div>
      <el-table :data="talkingListForHome" row-key="id" class="talking-table" ref="tableRef">
        <el-table-column>
          <template #default="{ row }">
            <div class="talkingArea" v-if="row.messages && row.messages.length">
              <div class="talk-row" v-for="(msg, idx) in row.messages" :key="idx" :class="msg.role">
                <div class="ai-talking" v-if="msg.role === 'ai'">
                  <div class="talking-icon">
                    <img src="/src/assets/ai-talking-logo.png" alt="" />
                  </div>
                  <span class="talking-name">{{ msg.talkingName || 'AI面试官' }}</span>
                  <div class="content">
                    <p>{{ msg.text }}</p>
                  </div>
                </div>
                <div class="user-talking" v-if="msg.role === 'user'">
                  <div class="talking-icon"><img src="/src/assets/user.png" alt="" /></div>
                  <span class="talking-name">{{ msg.talkingName || row.talkingName }}</span>
                  <div class="content">
                    <p>{{ msg.text }}</p>
                  </div>
                </div>
              </div>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- 输入区：两种阶段都保留在底部 -->
    <div class="home-input-block">
      <div class="sendMessage">
        <div class="chat-input-wrap" :class="{ 'active-border': isActive }" @click="gotoClickInput">
          <textarea
            v-model="inputValue"
            class="chat-input"
            placeholder="给 AI 发送消息 "
            @keydown.enter.prevent="sendMessage()"
          ></textarea>
          <button
            class="bt-voice"
            type="button"
            @click.stop="gotoVoiceRecognition"
            :class="{ active: isListening }"
            :title="isListening ? '停止语音' : '语音输入'"
          >
            <img :src="voiceSrc" alt="" />
          </button>
          <button class="bt-send" type="button" @click.stop="handleClick">
            <img
              ref="sendIcon"
              :src="currentSrc"
              alt="发送"
              @mouseover="currentSrc = hoverSrc"
              @mouseout="currentSrc = originalSrc"
            />
          </button>
        </div>
        <!-- 入口卡片页（/）不展示：与综合对话页区分，见 isChatActive -->
        <div v-show="isChatActive" class="voice-toolbar">
          <button class="voice-action" type="button" @click="triggerAsrUpload">
            上传语音转文字
          </button>
          <button class="voice-action" type="button" @click="playLatestAiReply">
            朗读最新AI回复
          </button>
          <span v-if="isSpeaking" class="speaking-hint" aria-live="polite">正在朗读…</span>
        </div>
        <input
          ref="asrInputRef"
          type="file"
          accept="audio/*"
          class="asr-hidden"
          @change="handleAsrFileChange"
        />
      </div>
      <p class="home-mock-footer">AI可能会产生误差，请核实重要信息。</p>
    </div>
  </div>
</template>
<style lang="less" scoped>
.home-ai-mock {
  width: 100%;
}
.chatHeader {
  position: relative;
  .user {
    position: absolute;
    right: 40px;
    top: 20px;
  }
  display: flex;
  justify-content: center;
  align-items: center;
  flex-direction: column;
  width: 100%;
  height: 200px;
  span {
    color: rgba(107, 114, 128);
  }
}
.trackSelection {
  display: flex;
  justify-content: center;
  align-items: center;
  width: 100%;
  height: 200px;
  background-color: #fff;
  .mockInterview {
    box-sizing: border-box;
    padding-left: 15px;
    padding-top: 20px;
    margin-left: 10px;
    width: 400px;
    height: 180px;
    border: 1px solid gainsboro;
    border-radius: 10px;
    cursor: pointer;
    img {
      width: 40px;
      height: 40px;
      border-radius: 10px;
    }
    span {
      color: rgba(107, 114, 128);
      font-size: 14px;
    }
  }
  .mockInterview:hover {
    background-color: rgb(249, 250, 251);
  }
  .interviewReview {
    box-sizing: border-box;
    padding-left: 15px;
    padding-top: 20px;
    margin-left: 20px;
    width: 400px;
    height: 180px;
    border: 1px solid gainsboro;
    border-radius: 10px;
    cursor: pointer;
    img {
      width: 40px;
      height: 40px;
      border-radius: 10px;
    }
    span {
      color: rgba(107, 114, 128);
      font-size: 14px;
    }
  }
  .interviewReview:hover {
    background-color: rgb(249, 250, 251);
  }
}

/* 对话区在「已发送」态下顶替原 trackSelection 占位（约 200px 高区域 + 表格滚动） */
.home-mock-chat--replaces-cards {
  margin-top: 0;
  padding: 12px 8px 0;
  box-sizing: border-box;
  min-height: 200px;
  background-color: #fff;
}
.home-mock-chat-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
  padding-left: 4px;
}
.home-mock-back {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  padding: 0;
  border: 1px solid #e5e7eb;
  border-radius: 50%;
  background: #fff;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.06);
  color: #4b5563;
  cursor: pointer;
  transition:
    background 0.15s ease,
    border-color 0.15s ease,
    color 0.15s ease,
    box-shadow 0.15s ease;
}
.home-mock-back:hover {
  background: #f9fafb;
  border-color: #d1d5db;
  color: #111827;
  box-shadow: 0 2px 6px rgba(15, 23, 42, 0.08);
}
.home-mock-back:active {
  background: #f3f4f6;
}
.home-mock-back-icon {
  font-size: 18px;
}
.home-mock-chat-title {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  color: #1f2937;
}
.home-input-block {
  margin-top: 16px;
  padding: 0 8px 24px;
  box-sizing: border-box;
}
.talking-table {
  display: flex;
  width: 100%;
  height: 280px;
  overflow-y: auto;
  border: none;
  --el-table-border: none;
  --el-table-bg-color: transparent;
}
:deep(.el-table__inner-wrapper:before) {
  height: 0 !important;
}
:deep(.el-table--enable-row-hover .el-table__body tr:hover > td) {
  background-color: transparent;
}
.talking-table::-webkit-scrollbar {
  background-color: transparent;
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

.sendMessage {
  margin-top: 16px;
  width: 100%;
  background-color: #fff;
  .chat-input-wrap {
    display: flex;
    align-items: center;
    width: 100%;
    height: 50px;
    border: 1px solid gainsboro;
    border-radius: 10px;
    .chat-input {
      box-sizing: border-box;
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
      margin-right: 20px;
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
  .voice-toolbar {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 8px;
    margin-top: 10px;
    min-height: 28px;
    color: rgb(111, 108, 107);
  }
  .voice-action {
    padding: 4px 10px;
    font-size: 13px;
    border: 1px solid #e5e7eb;
    border-radius: 8px;
    background: #fff;
    cursor: pointer;
    color: #374151;
  }
  .voice-action:hover {
    background: #f9fafb;
  }
  .speaking-hint {
    margin-left: 8px;
    font-size: 14px;
  }
  .asr-hidden {
    display: none;
  }
}
.home-mock-footer {
  margin-top: 12px;
  text-align: center;
  font-size: 12px;
  color: #9ca3af;
}
</style>
