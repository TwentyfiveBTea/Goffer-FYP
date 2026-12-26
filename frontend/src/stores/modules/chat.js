import { useUserStore } from './user'
import { ref, onMounted, nextTick } from 'vue'
import { defineStore } from 'pinia'
import { useSpeech } from '@/composables/useSpeech'
const { inputValue } = useSpeech()

const LS_HISTORY = 'chat-historyList'
const LS_TALKING_GENERAL = 'chat-talkingList'
const LS_INTERVIEW_SESSION = 'interviewSessionId'

/** 模拟面试（general）首页刷新后的默认首屏，不持久化整段聊天 */
const GENERAL_TALKING_INITIAL = () => [
  {
    id: 'tk-001',
    talkingName: 'AI面试官',
    messages: [
      {
        role: 'ai',
        text: ' 欢迎来到您的模拟面试环节。我已经准备好了。为了定制技术问题，请从下面的选项中选择您喜欢的方向。 ',
      },
    ],
  },
]

/** 前端开发模拟面试页进入时的默认首屏（仅一条欢迎语） */
const LLM_TALKING_INITIAL = () => [
  {
    id: 'hmtk-001',
    talkingName: 'AI面试官',
    messages: [
      {
        role: 'ai',
        text: ' 欢迎来到本次模拟面试！很欣喜你选择了前端开发方向，接下来我会围绕前端开发相关技术为你出题，看看你对前端开发知识的掌握程度，准备好了我们就开启这场面试之旅啦。 ',
      },
    ],
  },
]

/** 后端开发模拟面试页进入时的默认首屏（仅一条欢迎语） */
const AIgo_TALKING_INITIAL = () => [
  {
    id: 'jatk-001',
    talkingName: 'AI面试官',
    messages: [
      {
        role: 'ai',
        text: ' 欢迎来到本次模拟面试！很欣喜你选择了后端开发方向，接下来我会围绕后端开发相关技术为你出题，看看你对后端开发知识的掌握程度，准备好了我们就开启这场面试之旅啦。 ',
      },
    ],
  },
]

export const useChatStore = defineStore('chat', () => {
  const userStore = useUserStore()
  // 当前会话 id：侧栏高亮、普通对话 /goffer/chat、历史记录路由等主要复用
  const currentSessionId = ref('')
  /** 模拟面试 HTML/Java 专用：仅用于 POST /goffer/interview，与普通对话 session 隔离 */
  const interviewSessionId = ref('')
  const sessions = ref([
    {
      id: '1',
      title: '后端开发校招面试',
      track: 'html',
      messages: [
        {
          role: 'ai',
          talkingName: 'AI面试官',
          text: ' 欢迎来到本次模拟面试！很欣喜你选择了后端开发方向，接下来我会围绕后端开发相关技术为你出题，看看你对后端开发知识的掌握程度，准备好了我们就开启这场面试之旅啦。 ',
        }
      ]
    }
  ])

  //  新建会话时先不锁定 track，等首条消息根据 currentTab 再确定归属
  function createSession(title = '新对话', currentTab = '') {
    const id = `s_${Date.now()}`
    sessions.value.unshift({ id, title, messages: [], track: currentTab || '' })
    currentSessionId.value = id
    localStorage.setItem('currentSessionId', id)
    localStorage.setItem('chatSessions', JSON.stringify(sessions.value))
  }
  // 技术栈得分细分（可后续接接口）
  const techScores = ref([
    { name: 'Java 基础 (Java Basics)', percent: 82 },
    { name: 'MySQL 数据库 (MySQL Database)', percent: 95 },
    { name: 'Spring Boot', percent: 78 },
    { name: 'JavaScript', percent: 88 },
    { name: 'Vue.js', percent: 70 },
  ])

  // 模拟面试历史（可后续接接口）
  const historyList = ref([
    {
      id: 'INT-001',
      date: '2023-11-20 14:30',
      scores: [
        { name: 'JAVA', value: 90 },
        { name: 'SPRING', value: 85 },
      ],
      candidateName: userStore.displayName,
      messages: [
        {
          role: 'ai',
          text: '你好。欢迎参加今天的Java 后端开发面试。首先,你能简单介绍一下你自己,并聊聊你对 Java 集合框架的理解吗?',
        },
        {
          role: 'user',
          text: '你好。我是一名有3年经验的后端开发。关于Java 集合框架,我认为它主要分为 Collection 和 Map 两个体系。Collection 接口下主要有List、Set 和 Queue...',
        },
        {
          role: 'ai',
          text: '回答得很好。那你能深入讲讲 HashMap的底层实现原理,以及在Java 8中做了哪些优化吗?',
        },
      ],
    },
    {
      id: 'INT-002',
      date: '2023-11-18 09:15',
      scores: [
        { name: 'MYSQL', value: 92 },
        { name: 'REDIS', value: 78 },
      ],
      candidateName: '李四',
      messages: [],
    },
    {
      id: 'INT-003',
      date: '2023-11-15 16:45',
      scores: [
        { name: 'VUE.JS', value: 88 },
        { name: 'NODE', value: 82 },
      ],
      candidateName: '王五',
      messages: [],
    },
    {
      id: 'INT-004',
      date: '2023-11-12 11:00',
      scores: [{ name: 'SYSTEM DESIGN', value: 85 }],
      candidateName: '赵六',
      messages: [],
    },
    {
      id: 'INT-005',
      date: '2023-11-10 14:00',
      scores: [
        { name: 'REACT', value: 91 },
        { name: 'JS', value: 87 },
      ],
      candidateName: '钱七',
      messages: [],
    },
  ])
  //模拟面试对话表（可后续接接口）；刷新后重置为引导语，完整记录在 historyList
  const talkingList = ref(GENERAL_TALKING_INITIAL())
  // 大模型方向模拟面试对话表
  const LLMTalkingList = ref(LLM_TALKING_INITIAL())
  // 算法方向模拟面试对话表
  const AIgoTalkingList = ref(AIgo_TALKING_INITIAL())
  // 根据赛道获取初始引导消息，给新建会话首屏渲染使用
  function getInitialMessagesByTrack(track) {
    let source
    if (track === 'llm') {
      source = LLMTalkingList.value?.[0]?.messages || []
    } else if (track === 'aigo') {
      source = AIgoTalkingList.value?.[0]?.messages || []
    } else {
      source = talkingList.value?.[0]?.messages || []
    }
    return source.map((m) => ({ ...m }))
  }

  function persistHistoryList() {
    localStorage.setItem(LS_HISTORY, JSON.stringify(historyList.value))
  }

  /** 历史与回顾里不展示「无正文的 AI 气泡」（流失败或未输出时占位） */
  function snapshotMessagesForHistory(messages) {
    if (!Array.isArray(messages)) return []
    return messages
      .filter((m) => !(m.role === 'ai' && !String(m.text ?? '').trim()))
      .map((m) => JSON.parse(JSON.stringify(m)))
  }

  /**
   * 将当前 general 会话的 messages 镜像到 historyList（按 linkedSessionId 关联），供面试回顾页展开查看。
   */
  function mirrorGeneralSessionToHistory() {
    const sid = currentSessionId.value
    if (!sid) return
    const sess = sessions.value.find((s) => s.id === sid)
    if (!sess || sess.track !== 'general') return
    if (!sess.messages?.length) return

    let h = historyList.value.find((x) => x.linkedSessionId === sid)
    if (!h) {
      h = {
        id: `INT-${Date.now()}`,
        date: new Date().toLocaleString('zh-CN', { hour12: false }),
        scores: [],
        candidateName: userStore.displayName,
        messages: [],
        linkedSessionId: sid,
      }
      historyList.value.unshift(h)
    }
    h.messages = snapshotMessagesForHistory(sess.messages)
    if (sess.title && sess.title !== '新对话') {
      h.sessionTitle = sess.title
    }
    persistHistoryList()
  }

  /** 刷新后模拟面试主界面只保留引导语，当前会话清空（历史在 historyList） */
  function resetGeneralTalkingListAfterRefresh() {
    talkingList.value = JSON.parse(JSON.stringify(GENERAL_TALKING_INITIAL()))
    currentSessionId.value = ''
    localStorage.removeItem('currentSessionId')
    try {
      localStorage.removeItem(LS_TALKING_GENERAL)
    } catch {
      /* ignore */
    }
  }

  /**
   * 每次进入「前端开发模拟面试」页：清空列表与持久化，并移除 track=llm 的会话行，避免与旧会话串话。
   */
  function resetLLMMockInterviewOnEnter() {
    LLMTalkingList.value = JSON.parse(JSON.stringify(LLM_TALKING_INITIAL()))
    try {
      localStorage.removeItem('chat-LLMTalkingList')
    } catch {
      /* ignore */
    }
    const removedIds = new Set(
      sessions.value.filter((s) => s.track === 'llm').map((s) => s.id),
    )
    sessions.value = sessions.value.filter((s) => s.track !== 'llm')
    if (removedIds.has(interviewSessionId.value)) {
      interviewSessionId.value = ''
      try {
        localStorage.removeItem(LS_INTERVIEW_SESSION)
      } catch {
        /* ignore */
      }
    }
    if (removedIds.has(currentSessionId.value)) {
      currentSessionId.value = sessions.value[0]?.id || ''
      try {
        localStorage.setItem('currentSessionId', currentSessionId.value)
      } catch {
        /* ignore */
      }
    }
    try {
      localStorage.setItem('chatSessions', JSON.stringify(sessions.value))
    } catch {
      /* ignore */
    }
  }

  /**
   * 每次进入「后端开发模拟面试」页：清空列表与持久化，并移除 track=aigo 的会话行，避免与旧会话串话。
   */
  function resetAIgoMockInterviewOnEnter() {
    AIgoTalkingList.value = JSON.parse(JSON.stringify(AIgo_TALKING_INITIAL()))
    try {
      localStorage.removeItem('chat-AIgoTalkingList')
    } catch {
      /* ignore */
    }
    const removedIds = new Set(
      sessions.value.filter((s) => s.track === 'aigo').map((s) => s.id),
    )
    sessions.value = sessions.value.filter((s) => s.track !== 'aigo')
    if (removedIds.has(interviewSessionId.value)) {
      interviewSessionId.value = ''
      try {
        localStorage.removeItem(LS_INTERVIEW_SESSION)
      } catch {
        /* ignore */
      }
    }
    if (removedIds.has(currentSessionId.value)) {
      currentSessionId.value = sessions.value[0]?.id || ''
      try {
        localStorage.setItem('currentSessionId', currentSessionId.value)
      } catch {
        /* ignore */
      }
    }
    try {
      localStorage.setItem('chatSessions', JSON.stringify(sessions.value))
    } catch {
      /* ignore */
    }
  }

  // 模拟面试-发送消息
  function addMessage(inputValueRef, currentTab) {
    const text = inputValueRef.value?.trim()
    if (!text) return
    const tab = currentTab?.value || currentTab || 'general'

    // 兼容原页面展示：仍更新对应 talkingList（不作为历史主数据源）
    const newItem = {
      id: `s_${Date.now()}`,
      talkingName: userStore.displayName,
      messages: [{ role: 'user', text }],
    }
    switch (tab) {
      case 'general':
        talkingList.value.push(newItem)
        break
      case 'llm':
        LLMTalkingList.value.push(newItem)
        try {
          localStorage.setItem('chat-LLMTalkingList', JSON.stringify(LLMTalkingList.value))
        } catch {
          /* ignore */
        }
        break
      case 'aigo':
        AIgoTalkingList.value.push(newItem)
        try {
          localStorage.setItem('chat-AIgoTalkingList', JSON.stringify(AIgoTalkingList.value))
        } catch {
          /* ignore */
        }
        break
      default:
        talkingList.value.push(newItem)
    }

    // 统一归档到 sessions（llm/aigo 与普通对话 session 隔离，避免误用综合对话的 currentSessionId）
    let targetSession
    if (tab === 'llm' || tab === 'aigo') {
      if (interviewSessionId.value) {
        targetSession = sessions.value.find((s) => s.id === interviewSessionId.value)
      }
      if (!targetSession) {
        targetSession = sessions.value.find((s) => s.id === currentSessionId.value)
      }
      const wrongTrack =
        targetSession &&
        targetSession.track &&
        targetSession.track !== tab &&
        targetSession.track !== ''
      if (!targetSession || wrongTrack) {
        createSession('新对话', tab)
        targetSession = sessions.value.find((s) => s.id === currentSessionId.value)
      }
      if (!targetSession) return
      interviewSessionId.value = targetSession.id
      localStorage.setItem(LS_INTERVIEW_SESSION, interviewSessionId.value)
      currentSessionId.value = targetSession.id
      localStorage.setItem('currentSessionId', currentSessionId.value)
    } else {
      targetSession = sessions.value.find((s) => s.id === currentSessionId.value)
      if (!targetSession) {
        createSession('新对话')
        targetSession = sessions.value.find((s) => s.id === currentSessionId.value)
      }
      if (!targetSession) return
    }

    if (!targetSession.track) {
      targetSession.track = tab
    }
    if (!targetSession.messages) {
      targetSession.messages = []
    }
    // 新建会话首次发送时，先注入该赛道的原有引导 messages，再追加用户消息
    if (targetSession.messages.length === 0) {
      targetSession.messages = getInitialMessagesByTrack(tab)
    }

    const userMessage = {
      role: 'user',
      talkingName: userStore.displayName,
      text,
    }
    targetSession.messages.push(userMessage)
    // 新对话命名
    const userMessageCount = targetSession.messages.filter((m) => m.role === 'user').length
    if ((targetSession.title === '新对话' || !targetSession.title) && userMessageCount === 1) {
      if (tab === 'llm') {
        targetSession.title = '模拟前端开发面试'
      } else if (tab === 'aigo') {
        targetSession.title = '模拟后端开发面试'
      } else {
        targetSession.title = text.replace(/\s+/g, ' ').slice(0, 16) || '新对话'
      }
    }

    localStorage.setItem('chatSessions', JSON.stringify(sessions.value))
    localStorage.setItem('currentSessionId', currentSessionId.value)
    inputValueRef.value = ''

    if (tab === 'general') {
      mirrorGeneralSessionToHistory()
    }
  }

  /** 流式开始前：在 general 最后一条对话里追加一条空的 AI 气泡（随后用 setStreamingAiTextGeneral 更新） */
  function beginStreamingAiGeneral() {
    const last = talkingList.value[talkingList.value.length - 1]
    if (last?.messages) {
      last.messages.push({ role: 'ai', text: '' })
    }
    const targetSession = sessions.value.find((s) => s.id === currentSessionId.value)
    if (targetSession?.messages) {
      targetSession.messages.push({
        role: 'ai',
        talkingName: 'AI面试官',
        text: '',
      })
      localStorage.setItem('chatSessions', JSON.stringify(sessions.value))
    }
    mirrorGeneralSessionToHistory()
  }

  /**
   * 流式失败或结束时仍无正文：去掉最后一条空的 AI 气泡（主界面 + sessions），并刷新历史快照（不含空 AI）。
   */
  function removeTrailingEmptyAiGeneral() {
    const last = talkingList.value[talkingList.value.length - 1]
    if (last?.messages?.length) {
      const lm = last.messages[last.messages.length - 1]
      if (lm?.role === 'ai' && !String(lm.text ?? '').trim()) {
        last.messages.pop()
      }
    }
    const targetSession = sessions.value.find((s) => s.id === currentSessionId.value)
    if (targetSession?.messages?.length) {
      const lm = targetSession.messages[targetSession.messages.length - 1]
      if (lm?.role === 'ai' && !String(lm.text ?? '').trim()) {
        targetSession.messages.pop()
        localStorage.setItem('chatSessions', JSON.stringify(sessions.value))
      }
    }
    mirrorGeneralSessionToHistory()
  }

  /** 流式过程中：把当前最后一条 AI 消息的文案替换为累计全文 */
  function setStreamingAiTextGeneral(fullText) {
    const last = talkingList.value[talkingList.value.length - 1]
    if (last?.messages?.length) {
      const lastMsg = last.messages[last.messages.length - 1]
      if (lastMsg?.role === 'ai') {
        lastMsg.text = fullText
      }
    }
    const targetSession = sessions.value.find((s) => s.id === currentSessionId.value)
    if (targetSession?.messages?.length) {
      const lastMsg = targetSession.messages[targetSession.messages.length - 1]
      if (lastMsg?.role === 'ai') {
        lastMsg.text = fullText
        localStorage.setItem('chatSessions', JSON.stringify(sessions.value))
      }
    }
    mirrorGeneralSessionToHistory()
  }

  // ---------- 前端(html)/后端(java) 模拟面试：走 POST /goffer/interview 流式，仅更新对应 talkingList 与 sessions（不写 historyList）----------

  /** 与面试会话行对齐：优先 interviewSessionId（与综合对话 currentSessionId 分离） */
  function sessionIdForInterviewUi() {
    return interviewSessionId.value || currentSessionId.value
  }

  /**  流式开始前：在 html 赛道最后一条追加空 AI 气泡 */
  function beginStreamingAiHtml() {
    const last =LLMTalkingList.value[LLMTalkingList.value.length - 1]
    if (last?.messages) {
      last.messages.push({ role: 'ai', text: '' })
    }
    const targetSession = sessions.value.find((s) => s.id === sessionIdForInterviewUi())
    if (targetSession?.messages) {
      targetSession.messages.push({
        role: 'ai',
        talkingName: 'AI面试官',
        text: '',
      })
      localStorage.setItem('chatSessions', JSON.stringify(sessions.value))
    }
  }

  function setStreamingAiTextHtml(fullText) {
    const last =LLMTalkingList.value[LLMTalkingList.value.length - 1]
    if (last?.messages?.length) {
      const lastMsg = last.messages[last.messages.length - 1]
      if (lastMsg?.role === 'ai') {
        lastMsg.text = fullText
      }
    }
    const targetSession = sessions.value.find((s) => s.id === sessionIdForInterviewUi())
    if (targetSession?.messages?.length) {
      const lastMsg = targetSession.messages[targetSession.messages.length - 1]
      if (lastMsg?.role === 'ai') {
        lastMsg.text = fullText
        localStorage.setItem('chatSessions', JSON.stringify(sessions.value))
      }
    }
  }

  function removeTrailingEmptyAiHtml() {
    const last =LLMTalkingList.value[LLMTalkingList.value.length - 1]
    if (last?.messages?.length) {
      const lm = last.messages[last.messages.length - 1]
      if (lm?.role === 'ai' && !String(lm.text ?? '').trim()) {
        last.messages.pop()
      }
    }
    const targetSession = sessions.value.find((s) => s.id === sessionIdForInterviewUi())
    if (targetSession?.messages?.length) {
      const lm = targetSession.messages[targetSession.messages.length - 1]
      if (lm?.role === 'ai' && !String(lm.text ?? '').trim()) {
        targetSession.messages.pop()
        localStorage.setItem('chatSessions', JSON.stringify(sessions.value))
      }
    }
  }

  /**  流式开始前：java 赛道 */
  function beginStreamingAiJava() {
    const last = AIgoTalkingList.value[AIgoTalkingList.value.length - 1]
    if (last?.messages) {
      last.messages.push({ role: 'ai', text: '' })
    }
    const targetSession = sessions.value.find((s) => s.id === sessionIdForInterviewUi())
    if (targetSession?.messages) {
      targetSession.messages.push({
        role: 'ai',
        talkingName: 'AI面试官',
        text: '',
      })
      localStorage.setItem('chatSessions', JSON.stringify(sessions.value))
    }
  }

  function setStreamingAiTextJava(fullText) {
    const last = AIgoTalkingList.value[AIgoTalkingList.value.length - 1]
    if (last?.messages?.length) {
      const lastMsg = last.messages[last.messages.length - 1]
      if (lastMsg?.role === 'ai') {
        lastMsg.text = fullText
      }
    }
    const targetSession = sessions.value.find((s) => s.id === sessionIdForInterviewUi())
    if (targetSession?.messages?.length) {
      const lastMsg = targetSession.messages[targetSession.messages.length - 1]
      if (lastMsg?.role === 'ai') {
        lastMsg.text = fullText
        localStorage.setItem('chatSessions', JSON.stringify(sessions.value))
      }
    }
  }

  function removeTrailingEmptyAiJava() {
    const last = AIgoTalkingList.value[AIgoTalkingList.value.length - 1]
    if (last?.messages?.length) {
      const lm = last.messages[last.messages.length - 1]
      if (lm?.role === 'ai' && !String(lm.text ?? '').trim()) {
        last.messages.pop()
      }
    }
    const targetSession = sessions.value.find((s) => s.id === sessionIdForInterviewUi())
    if (targetSession?.messages?.length) {
      const lm = targetSession.messages[targetSession.messages.length - 1]
      if (lm?.role === 'ai' && !String(lm.text ?? '').trim()) {
        targetSession.messages.pop()
        localStorage.setItem('chatSessions', JSON.stringify(sessions.value))
      }
    }
  }

  /** 语音面试 SSE：追加一条用户气泡（与 addMessage 中 java 分支结构一致） */
  function appendJavaVoiceUserMessage(text) {
    const t = String(text ?? '').trim()
    if (!t) return
    AIgoTalkingList.value.push({
      id: `jvu-${Date.now()}`,
      talkingName: userStore.displayName,
      messages: [{ role: 'user', talkingName: userStore.displayName, text: t }],
    })
    try {
      localStorage.setItem('chat-AIgoTalkingList', JSON.stringify(AIgoTalkingList.value))
    } catch {
      /* ignore */
    }
    const targetSession = sessions.value.find((s) => s.id === sessionIdForInterviewUi())
    if (targetSession?.messages) {
      targetSession.messages.push({
        role: 'user',
        talkingName: userStore.displayName,
        text: t,
      })
      localStorage.setItem('chatSessions', JSON.stringify(sessions.value))
    }
  }

  /** 语音面试：同一段用户 ASR 流式更新最后一条用户文案（若其后已插入 AI 气泡，仍向前找到最后一条 user） */
  function updateLastJavaVoiceUserMessage(text) {
    const t = String(text ?? '').trim()
    if (!t) return
    const last = AIgoTalkingList.value[AIgoTalkingList.value.length - 1]
    if (last?.messages?.length) {
      for (let i = last.messages.length - 1; i >= 0; i--) {
        if (last.messages[i]?.role === 'user') {
          last.messages[i].text = t
          try {
            localStorage.setItem('chat-AIgoTalkingList', JSON.stringify(AIgoTalkingList.value))
          } catch {
            /* ignore */
          }
          const targetSession = sessions.value.find((s) => s.id === sessionIdForInterviewUi())
          if (targetSession?.messages?.length) {
            for (let j = targetSession.messages.length - 1; j >= 0; j--) {
              if (targetSession.messages[j]?.role === 'user') {
                targetSession.messages[j].text = t
                localStorage.setItem('chatSessions', JSON.stringify(sessions.value))
                break
              }
            }
          }
          return
        }
      }
    }
    appendJavaVoiceUserMessage(t)
  }

  /** 语音面试 SSE（前端赛道LLMTalkingList）：追加一条用户气泡，结构与 addMessage 中 html 分支一致 */
  function appendHtmlVoiceUserMessage(text) {
    const t = String(text ?? '').trim()
    if (!t) return
   LLMTalkingList.value.push({
      id: `hvu-${Date.now()}`,
      talkingName: userStore.displayName,
      messages: [{ role: 'user', talkingName: userStore.displayName, text: t }],
    })
    try {
      localStorage.setItem('chat-LLMTalkingList', JSON.stringify(LLMTalkingList.value))
    } catch {
      /* ignore */
    }
    const targetSession = sessions.value.find((s) => s.id === sessionIdForInterviewUi())
    if (targetSession?.messages) {
      targetSession.messages.push({
        role: 'user',
        talkingName: userStore.displayName,
        text: t,
      })
      localStorage.setItem('chatSessions', JSON.stringify(sessions.value))
    }
  }

  /** 语音面试（前端赛道）：同一段用户 ASR 流式更新最后一条用户文案（若其后已插入 AI 气泡，仍向前找到最后一条 user） */
  function updateLastHtmlVoiceUserMessage(text) {
    const t = String(text ?? '').trim()
    if (!t) return
    const last =LLMTalkingList.value[LLMTalkingList.value.length - 1]
    if (last?.messages?.length) {
      for (let i = last.messages.length - 1; i >= 0; i--) {
        if (last.messages[i]?.role === 'user') {
          last.messages[i].text = t
          try {
            localStorage.setItem('chat-LLMTalkingList', JSON.stringify(LLMTalkingList.value))
          } catch {
            /* ignore */
          }
          const targetSession = sessions.value.find((s) => s.id === sessionIdForInterviewUi())
          if (targetSession?.messages?.length) {
            for (let j = targetSession.messages.length - 1; j >= 0; j--) {
              if (targetSession.messages[j]?.role === 'user') {
                targetSession.messages[j].text = t
                localStorage.setItem('chatSessions', JSON.stringify(sessions.value))
                break
              }
            }
          }
          return
        }
      }
    }
    appendHtmlVoiceUserMessage(t)
  }

  /**
   * 面试流：只更新 interviewSessionId 与对应 session 行，不把综合对话的 currentSessionId 与面试后端 id 混写。
   */
  function syncHtmlJavaSessionIdFromBackend(backendId) {
    if (backendId == null || backendId === '' || backendId === 0 || backendId === '0') return
    const bid = String(backendId).trim()
    if (!bid || bid === '0') return
    const oldId = interviewSessionId.value || currentSessionId.value
    if (oldId === bid) return
    const sess = sessions.value.find((s) => s.id === oldId)
    if (sess) sess.id = bid
    interviewSessionId.value = bid
    localStorage.setItem(LS_INTERVIEW_SESSION, bid)
    if (currentSessionId.value === oldId) {
      currentSessionId.value = bid
      localStorage.setItem('currentSessionId', bid)
    }
    localStorage.setItem('chatSessions', JSON.stringify(sessions.value))
  }

  /** 流里首次出现服务端 sessionId 时，把本地 s_ 会话 id 换成真实 id，避免下一条仍传无效 id */
  function syncGeneralSessionIdFromBackend(backendId) {
    if (backendId == null || backendId === '' || backendId === 0 || backendId === '0') return
    const bid = String(backendId).trim()
    if (!bid || bid === '0') return
    const oldId = currentSessionId.value
    if (oldId === bid) return
    const sess = sessions.value.find((s) => s.id === oldId)
    if (sess) sess.id = bid
    const h = historyList.value.find((x) => x.linkedSessionId === oldId)
    if (h) h.linkedSessionId = bid
    currentSessionId.value = bid
    localStorage.setItem('currentSessionId', bid)
    localStorage.setItem('chatSessions', JSON.stringify(sessions.value))
    persistHistoryList()
  }

  //  普通对话接口返回后，把 AI 回复挂到当前 general 赛道最后一条与对应 session（与 POST /goffer/chat 配合）
  function appendAiReplyForGeneral(aiText) {
    const text = (aiText || '').trim()
    if (!text) return
    const last = talkingList.value[talkingList.value.length - 1]
    if (last?.messages) {
      last.messages.push({ role: 'ai', text })
    }
    const targetSession = sessions.value.find((s) => s.id === currentSessionId.value)
    if (targetSession?.messages) {
      targetSession.messages.push({
        role: 'ai',
        talkingName: 'AI面试官',
        text,
      })
      localStorage.setItem('chatSessions', JSON.stringify(sessions.value))
    }
    mirrorGeneralSessionToHistory()
  }

  // 追加历史记录的消息
  function addHistoryMessage(inputValueRef, id) {
    const text = inputValueRef.value?.trim()
    if (!text) return

    const targetSession = sessions.value.find((session) => session.id === id)
    if (!targetSession) return

    if (!targetSession.messages) {
      targetSession.messages = []
    }
    targetSession.messages.push({
      role: 'user',
      talkingName: userStore.displayName,
      text,
    })
    localStorage.setItem('chatSessions', JSON.stringify(sessions.value))
    inputValueRef.value = ''
  }
  onMounted(() => {
    const savedHistory = localStorage.getItem(LS_HISTORY)
    if (savedHistory) {
      try {
        historyList.value = JSON.parse(savedHistory)
      } catch {
        /* keep seed */
      }
    }

    const savedSessions = localStorage.getItem('chatSessions')
    if (savedSessions) {
      sessions.value = JSON.parse(savedSessions)
      sessions.value = sessions.value.map((s) => ({
        ...s,
        track: s.track || 'general',
      }))
    }

    // 刷新后：模拟面试主界面不恢复中间聊天，仅保留引导语；完整对话在 historyList + 面试回顾
    resetGeneralTalkingListAfterRefresh()
    try {
      localStorage.removeItem('chat-LLMTalkingList')
    } catch {
      /* ignore */
    }
    try {
      localStorage.removeItem('chat-AIgoTalkingList')
    } catch {
      /* ignore */
    }
    const savedInterviewSid = localStorage.getItem(LS_INTERVIEW_SESSION)
    if (savedInterviewSid) {
      interviewSessionId.value = savedInterviewSid
    }
  })
  return {
    AIgoTalkingList,
   LLMTalkingList,
    inputValue,
    addMessage,
    beginStreamingAiGeneral,
    removeTrailingEmptyAiGeneral,
    setStreamingAiTextGeneral,
    beginStreamingAiHtml,
    setStreamingAiTextHtml,
    removeTrailingEmptyAiHtml,
    beginStreamingAiJava,
    setStreamingAiTextJava,
    removeTrailingEmptyAiJava,
    appendJavaVoiceUserMessage,
    updateLastJavaVoiceUserMessage,
    appendHtmlVoiceUserMessage,
    updateLastHtmlVoiceUserMessage,
    syncHtmlJavaSessionIdFromBackend,
    syncGeneralSessionIdFromBackend,
    appendAiReplyForGeneral,
    addHistoryMessage,
    talkingList,
    sessions,
    currentSessionId,
    interviewSessionId,
    createSession,
    techScores,
    historyList,
    resetAIgoMockInterviewOnEnter,
    resetLLMMockInterviewOnEnter,
  }
})
