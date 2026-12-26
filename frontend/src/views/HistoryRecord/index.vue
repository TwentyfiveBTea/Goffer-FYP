<script setup>
import { useUserStore } from '@/stores/modules/user'
import MarkdownMessage from '@/components/MarkdownMessage.vue'
import { ref, onMounted, nextTick, watch, computed } from 'vue'
import originalSrc from '@/assets/send.png'
import hoverSrc from '@/assets/send-active.png'
import { useSpeech } from '@/composables/useSpeech'
import normalVoiceSrc from '@/assets/voice.png'
import activeVoiceSrc from '@/assets/voice-active.png'
import { ElMessage } from 'element-plus'
import { useChatStore } from '@/stores/modules/chat'
import { useRoute } from 'vue-router'
import { getChatMessage } from '@/apis/chat'

const userStore = useUserStore()
const route = useRoute()
const chatStore = useChatStore()

const sendIcon = ref(null)
const currentSrc = ref(originalSrc)
const voiceSrc = ref(normalVoiceSrc)
const isListening = ref(false)
const isActive = ref(false)
const { startRecognition, stopRecognition, inputValue } = useSpeech()

/** 与侧栏点击「最近记录」一致：路由上的会话 id（后端 sessionId） */
const sessionId = computed(() => {
  const p = route.params.id
  if (p == null || p === '') return ''
  return String(p)
})

const scrollRef = ref(null)

const messages = ref([])
const loading = ref(false)

function normalizeChatMessages(body) {
  let list = []
  if (body == null) return []
  if (Array.isArray(body)) list = body
  else if (Array.isArray(body.messages)) list = body.messages
  else if (Array.isArray(body.records)) list = body.records
  else if (Array.isArray(body.list)) list = body.list
  return list.map((m) => {
    const r = String(m?.role ?? m?.sender ?? '').toLowerCase()
    let role = 'user'
    if (['ai', 'assistant', 'interviewer', 'bot'].includes(r)) role = 'ai'
    const text = m?.text ?? m?.content ?? m?.message ?? ''
    const talkingName = m?.talkingName ?? m?.senderName
    return { role, text: String(text), talkingName }
  })
}

async function fetchChatMessages() {
  const sid = sessionId.value
  console.log('当前对话的sessionId', sid)
  if (!sid) {
    messages.value = []
    return
  }
  loading.value = true
  try {
    const res = await getChatMessage(sid)
    console.log('聊天对话历史记录', res)
    messages.value = normalizeChatMessages(res?.data?.data)
    console.log('获取聊天对话历史记录成功', messages.value)
  } catch (e) {
    console.error('getChatMessage', e)
    messages.value = []
    ElMessage.error('加载聊天记录失败')
  } finally {
    loading.value = false
  }
}

async function scrollToBottom() {
  await nextTick()
  const el = scrollRef.value
  if (!el) return
  el.scrollTop = el.scrollHeight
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

const inputValueRef = inputValue

const sendMessage = async () => {
  chatStore.addHistoryMessage(inputValueRef, sessionId.value)
  await scrollToBottom()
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

onMounted(() => {
  fetchChatMessages()
})

watch(sessionId, () => {
  fetchChatMessages()
})

watch(
  messages,
  async () => {
    await scrollToBottom()
  },
  { deep: true },
)
</script>

<template>
  <div class="conversation history-record">
    <div class="conversation-head">
      <h1>历史记录</h1>
    </div>
    <div class="history-content">
      <div class="dialog-record" v-if="sessionId">
        <div class="talking-table" ref="scrollRef">
          <template v-if="loading">
            <div class="dialog-null-record">加载中…</div>
          </template>
          <template v-else-if="!messages.length">
            <div class="dialog-null-record">暂无聊天记录</div>
          </template>
          <div v-else class="talkingArea">
            <div class="talk-row" v-for="(msg, idx) in messages" :key="idx" :class="msg.role">
              <div class="ai-talking" v-if="msg.role === 'ai'">
                <div class="talking-icon"><img src="@/assets/sideBar-logoimg.jpg" alt="" /></div>
                <div class="talking-name">{{ msg.talkingName || 'AI面试官' }}</div>
                <div class="content">
                  <MarkdownMessage :text="msg.text" />
                </div>
              </div>
              <div class="user-talking" v-if="msg.role === 'user'">
                <div class="talking-icon"><img src="@/assets/user.png" alt="" /></div>
                <div class="talking-name">{{ userStore.displayName }}</div>
                <div class="content">
                  <p>{{ msg.text }}</p>
                </div>
              </div>
            </div>
          </div>
        </div>
      </div>
      <div v-else class="dialog-record dialog-record--empty">
        <div class="dialog-null-record">请从历史记录中选择对话</div>
      </div>
    </div>

    <div class="chat-input-wrap" :class="{ 'active-border': isActive }" @click="gotoClickInput">
      <textarea
        aria-label="输入消息"
        v-model="inputValue"
        class="chat-input"
        placeholder="输入消息…"
        @keydown.enter.prevent="sendMessage()"
      ></textarea>

      <button
        class="bt-voice"
        @click="gotoVoiceRecognition"
        :class="{ active: isListening }"
        :title="isListening ? ' 停止语音 ' : '语音输入'"
      >
        <img :src="voiceSrc" alt="" />
      </button>
      <button class="bt-send" aria-label="发送" type="button" @click="handleClick">
        <img
          ref="sendIcon"
          :src="currentSrc"
          alt=""
          @mouseover="currentSrc = hoverSrc"
          @mouseout="currentSrc = originalSrc"
        />
      </button>
    </div>
  </div>
</template>
