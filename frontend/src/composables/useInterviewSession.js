/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: 同一页面的文字、语音和设备控制共用面试编号，刷新后仅恢复本人未结束的监测面试
 */
import { onMounted, onBeforeUnmount, ref } from 'vue'
import { createVoiceInterviewSession, getInterviewMessage, InterviewMode } from '@/apis/chat'
import { listDevices } from '@/apis/hardware'
import { useChatStore } from '@/stores/modules/chat'

export function useInterviewSession(mode) {
  const chat = useChatStore()
  const track = mode === InterviewMode.FRONTEND ? 'llm' : 'aigo'
  const storageKey = 'goffer:monitored:' + track
  const session = ref('')
  const monitor = ref(null)
  let pending
  let disposed = false

  function bind(id, messages = []) {
    if (disposed) throw new Error('已离开面试')
    session.value = id
    chat.sessions.unshift({ id, title: '模拟面试', messages: [...messages], track })
    chat.interviewSessionId = id
    if (messages.length) {
      const list = track === 'llm' ? chat.LLMTalkingList : chat.AIgoTalkingList
      list.push({ id: 'restored-' + id, messages })
    }
    return id
  }

  async function restore(id) {
    try {
      await listDevices(id)
      const result = await getInterviewMessage(id, undefined, { mode })
      const messages = result.data.data.map((row) => ({
        role: row.role === 'candidate' ? 'user' : 'ai',
        text: row.content,
      }))
      bind(id, messages)
      monitor.value?.open()
    } catch {
      sessionStorage.removeItem(storageKey)
    }
  }

  function remember() {
    sessionStorage.setItem(storageKey, session.value)
  }

  function forget() {
    sessionStorage.removeItem(storageKey)
  }

  async function ensureSession() {
    if (pending) await pending
    if (session.value) return session.value
    if (!pending) {
      pending = createVoiceInterviewSession(mode)
        .then((id) => bind(id))
        .finally(() => {
          pending = null
        })
    }
    return pending
  }

  onMounted(() => {
    const saved = sessionStorage.getItem(storageKey)
    if (saved && performance.getEntriesByType('navigation')[0]?.type === 'reload') {
      pending = restore(saved).finally(() => {
        pending = null
      })
    } else {
      forget()
    }
  })
  onBeforeUnmount(() => {
    disposed = true
    forget()
  })
  return { session, ensureSession, monitor, remember, forget }
}
