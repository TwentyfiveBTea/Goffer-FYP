<script setup>
import { useUserStore } from '@/stores/modules/user'
import MarkdownMessage from '@/components/MarkdownMessage.vue'
import router from '@/router'
import { useRoute } from 'vue-router'
import { ref, computed, watch, nextTick, onMounted, onUnmounted } from 'vue'
import originalSrc from '@/assets/send.png'
import hoverSrc from '@/assets/send-active.png'
import { useSpeech } from '@/composables/useSpeech'
import normalVoiceSrc from '@/assets/voice.png'
import activeVoiceSrc from '@/assets/voice-active.png'
import InfinityRibbon from '@/components/InfinityRibbon.vue'
import TrackPicker from '@/components/TrackPicker.vue'
import { ArrowLeft, ArrowRight, Right } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { useChatStore } from '@/stores/modules/chat'
import { speechToText, textToSpeech } from '@/apis/voice'
import { streamGofferChat } from '@/utils/sseService'

const userStore = useUserStore()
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

/** 由路由决定：/home-mock-chat 为综合对话页；/ 为赛道入口 */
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

const selectedTrack = ref('/llm-mock')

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
  // 首次打开时恢复已有对话，站内点首页时则保留赛道入口。
  if (hasGeneralUserMessage() && route.path === '/' && !window.history.state?.back) {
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
  <section v-if="!isChatActive" class="landing">
    <InfinityRibbon />
    <h1>今天，想练哪一场？</h1>
    <p>选择一个方向，和 AI 面试官练习一轮。</p>
    <TrackPicker :selected="selectedTrack" @select="selectedTrack = $event" />
    <div class="landing-actions">
      <RouterLink class="action-primary" :to="selectedTrack">
        开始面试 <el-icon><Right /></el-icon>
      </RouterLink>
      <RouterLink class="action-link" to="/home-mock-chat">
        先聊一聊 <el-icon><ArrowRight /></el-icon>
      </RouterLink>
    </div>
  </section>
  <div v-else class="conversation">
    <div class="conversation-body">
      <div class="conversation-head">
        <button type="button" class="icon-control" @click="goBackToLanding" aria-label="返回首页">
          <el-icon><ArrowLeft /></el-icon>
        </button>
        <h1>自由对话</h1>
      </div>
      <el-table
        :show-header="false"
        height="100%"
        :data="talkingListForHome"
        row-key="id"
        class="talking-table"
        ref="tableRef"
      >
        <template #empty>
          <div class="chat-welcome">
            <InfinityRibbon />
            <h2>有什么想一起理清的问题？</h2>
            <p>聊聊技术难点，或练习如何表达你的思路。</p>
          </div>
        </template>
        <el-table-column>
          <template #default="{ row }">
            <div class="talkingArea" v-if="row.messages && row.messages.length">
              <div class="talk-row" v-for="(msg, idx) in row.messages" :key="idx" :class="msg.role">
                <div class="ai-talking" v-if="msg.role === 'ai'">
                  <div class="talking-icon">
                    <img src="@/assets/sideBar-logoimg.jpg" alt="" />
                  </div>
                  <span class="talking-name">{{ msg.talkingName || 'AI面试官' }}</span>
                  <div class="content">
                    <MarkdownMessage :text="msg.text" />
                  </div>
                </div>
                <div class="user-talking" v-if="msg.role === 'user'">
                  <div class="talking-icon"><img src="@/assets/user.png" alt="" /></div>
                  <span class="talking-name">{{ userStore.displayName }}</span>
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

    <div class="home-input-block">
      <div class="sendMessage">
        <div class="chat-input-wrap" :class="{ 'active-border': isActive }" @click="gotoClickInput">
          <textarea
            aria-label="输入消息"
            v-model="inputValue"
            class="chat-input"
            placeholder="给 AI 发送消息…"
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
          <button class="bt-send" aria-label="发送" type="button" @click.stop="handleClick">
            <img
              ref="sendIcon"
              :src="currentSrc"
              alt="发送"
              @mouseover="currentSrc = hoverSrc"
              @mouseout="currentSrc = originalSrc"
            />
          </button>
        </div>

        <div class="voice-toolbar">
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
      <p class="disclaimer">AI可能会产生误差，请核实重要信息。</p>
    </div>
  </div>
</template>
<style scoped>
.landing {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  text-align: center;
  min-height: calc(100dvh - var(--top-height));
  padding: 26px 0 clamp(64px, 14vh, 165px);
}
.landing .ribbon {
  margin-bottom: 18px;
}
.landing h1 {
  font-size: clamp(36px, 3.9vw, 60px);
  line-height: 1.18;
  letter-spacing: -0.04em;
}
.landing p {
  font-size: 18px;
  margin: 14px 0 26px;
  color: var(--muted);
}
.landing-actions {
  display: flex;
  align-items: center;
  gap: 28px;
  margin-top: 26px;
}
.chat-welcome {
  display: grid;
  justify-items: center;
  gap: 10px;
  color: var(--muted);
  line-height: 1.5;
}
.chat-welcome .ribbon {
  width: min(260px, 54vw, 32vh);
}
.chat-welcome h2 {
  font-size: clamp(20px, 3vw, 31px);
  color: var(--ink);
}
.chat-welcome p {
  font-size: 14px;
}
.voice-toolbar {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 14px;
  flex-wrap: wrap;
  margin-top: 12px;
  font-size: 13px;
  color: var(--muted);
}
.voice-action:hover {
  color: var(--blue);
}
.speaking-hint {
  color: var(--blue);
}
.asr-hidden {
  display: none;
}
@media (max-width: 660px) {
  .landing h1 {
    font-size: clamp(27px, 8.2vw, 39px);
  }
  .landing p {
    font-size: 14px;
    margin: 12px 0 22px;
  }
  .landing-actions {
    font-size: 14px;
    margin-top: 22px;
    gap: 22px;
  }
}
@media (max-height: 740px) {
  .landing {
    padding: 10px 0 48px;
  }
  .landing .ribbon {
    width: min(100%, 53vh);
  }
}
</style>
