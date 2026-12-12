<script setup>
import User from '@/components/User.vue'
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
  <div class="history-record">
    <div class="header" ref="header">
      <h3>历史记录</h3>
      <User class="userComponent" />
    </div>
    <div class="clear"></div>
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
                <div class="talking-icon"><img src="/src/assets/ai-talking-logo.png" alt="" /></div>
                <div class="talking-name">{{ msg.talkingName || 'AI面试官' }}</div>
                <div class="content">
                  <p>{{ msg.text }}</p>
                </div>
              </div>
              <div class="user-talking" v-if="msg.role === 'user'">
                <div class="talking-icon"><img src="/src/assets/user.png" alt="" /></div>
                <div class="talking-name">{{ msg.talkingName || '张三' }}</div>
                <div class="content">
                  <p>{{ msg.text }}</p>
                </div>
              </div>
            </div>
          </div>
        </div>
      </div>
      <div v-else class="dialog-record dialog-record--empty">
        <div class="dialog-null-record">请选择左侧会话</div>
      </div>
    </div>

    <div class="chat-input-wrap" :class="{ 'active-border': isActive }" @click="gotoClickInput">
      <textarea
        v-model="inputValue"
        class="chat-input"
        placeholder="或输入偏好..."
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
      <button class="bt-send" type="button">
        <img
          ref="sendIcon"
          :src="currentSrc"
          alt=""
          @mouseover="currentSrc = hoverSrc"
          @mouseout="currentSrc = originalSrc"
          @click="handleClick"
        />
      </button>
    </div>
  </div>
</template>

<style lang="less" scoped>
.history-record {
  width: 100%;

  .header {
    position: fixed;
    width: 850px;
    height: 50px;
    background-color: #fff;
    z-index: 10;
  }
  .userComponent {
    position: absolute;
    right: 40px;
    top: 0;
  }
  .clear {
    width: 100%;
    height: 50px;
  }
  .history-content {
    margin: 0 auto;
    width: 90%;
    height: 450px;
    .dialog-record {
      display: flex;
      width: 100%;
      height: 450px;
      overflow: hidden;
    }
    .dialog-record--empty {
      align-items: center;
      justify-content: center;
    }
  }
  .chat-input-wrap {
    display: flex;
    align-items: center;
    box-sizing: border-box;
    margin-top: 20px;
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
      margin-left: 10px;
      border: none;
      cursor: pointer;
      img {
        width: 20px;
        height: 30%;
      }
    }
    .bt-send {
      background: none;
      margin-left: 10px;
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
  .talking-table {
    display: flex;
    flex-direction: column;
    width: 100%;
    height: 450px;
    overflow-y: auto;
    border: none;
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
  }

  .talking-table::-webkit-scrollbar {
    background-color: transparent;
  }

  .dialog-null-record {
    display: flex;
    justify-content: center;
    align-items: center;
    width: 100%;
    min-height: 200px;
    flex: 1;
    font-size: 18px;
    color: rgba(130, 130, 130);
  }
}
</style>
