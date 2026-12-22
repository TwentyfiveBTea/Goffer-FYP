<script setup>
import { getAllChatTitles, getChatHistory } from '@/apis/chat'
import router from '@/router'
import { useChatStore } from '@/stores/modules/chat'
import { normalizeSessionIdParam } from '@/utils/sessionId'
import { ChatDotSquare, Plus, Search, Clock } from '@element-plus/icons-vue'
import { onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import User from '@/components/User.vue'

const historyOpen = ref(false)
const route = useRoute()
const chatStore = useChatStore()
const keyword = ref('')
const chatTitlesArray = ref([])
function handleNewChat() {
  historyOpen.value = false
  chatStore.createSession('新对话')
  router.push('/mock-interview')
}
function handleSelectSession(s) {
  historyOpen.value = false
  const sid = normalizeSessionIdParam(s.sessionId ?? s.id)
  chatStore.currentSessionId = sid
  localStorage.setItem('currentSessionId', sid)
  router.push({
    name: 'historyDialog',
    params: { id: sid },
  })
}

// 历史抽屉「最近记录」：非面试表现回顾页拉取 getAllChatTitles（/goffer/get-title）
async function fetchChatTitles() {
  if (['/interview-review', '/hardware-monitor'].includes(route.path)) return
  try {
    const chatTitles = await getAllChatTitles()
    const raw = chatTitles?.data?.data
    // console.log('获取所有对话标题', raw)
    chatTitlesArray.value = raw != null ? Object.values(raw) : []
    console.log('chatTitlesArray', chatTitlesArray.value)
  } catch (e) {
    console.error('fetchChatTitles', e)
    chatTitlesArray.value = []
  }
}

// 聊天历史查询
const searchResultList = ref([])
const searchPanelVisible = ref(false)
const searchLoading = ref(false)
let searchDebounceTimer = null

function formatSessionTime(isoOrStr) {
  if (!isoOrStr) return ''
  const data = new Date(isoOrStr)
  if (Number.isNaN(data.getTime())) return String(isoOrStr)
  const now = new Date()
  if (
    data.getFullYear() === now.getFullYear() &&
    data.getMonth() === now.getMonth() &&
    data.getDate() === now.getDate()
  ) {
    return '今天'
  }
  return `${data.getMonth() + 1}月${data.getDate()}日`
}

async function searchChatHistory(k) {
  const q = typeof k === 'string' ? k.trim() : String(k || '').trim()
  if (!q) {
    searchResultList.value = []
    searchPanelVisible.value = false
    return
  }
  searchLoading.value = true
  try {
    const res = await getChatHistory(q)
    const body = res?.data
    const raw = body?.data
    searchResultList.value = Array.isArray(raw) ? raw : []
    searchPanelVisible.value = true
  } catch (e) {
    console.error('searchChatHistory', e)
    searchResultList.value = []
    searchPanelVisible.value = false
  } finally {
    searchLoading.value = false
  }
}

function onSearchInput() {
  const keywordInput = keyword.value.trim()
  if (searchDebounceTimer) clearTimeout(searchDebounceTimer)
  if (!keywordInput) {
    searchResultList.value = []
    searchPanelVisible.value = false
    return
  }
  searchDebounceTimer = setTimeout(() => {
    searchChatHistory(keywordInput)
  }, 320)
}

function onSearchFocus() {
  const keywordInput = keyword.value.trim()
  if (keywordInput) searchChatHistory(keywordInput)
}

function onPickSearchResult(row) {
  handleSelectSession(row)
  searchPanelVisible.value = false
}
onMounted(fetchChatTitles)
watch(
  () => route.path,
  () => {
    historyOpen.value = false
    fetchChatTitles()
  },
)
</script>

<template>
  <header class="app-header">
    <RouterLink to="/" class="brand">
      <img src="@/assets/sideBar-logoimg.jpg" alt="" />Goffer
    </RouterLink>
    <nav class="glass" aria-label="主导航">
      <RouterLink
        to="/"
        :class="{
          current: ['/', '/mock-interview', '/llm-mock', '/aigo-mock'].includes(route.path),
        }"
        >首页</RouterLink
      >
      <RouterLink
        to="/home-mock-chat"
        :class="{ current: route.name === 'homeAiMockChat' || route.name === 'historyDialog' }"
        >自由对话</RouterLink
      >
      <RouterLink to="/hardware-monitor" active-class="current">硬件监测</RouterLink>
      <RouterLink to="/interview-review" active-class="current">面试回顾</RouterLink>
    </nav>
    <div class="tools">
      <button
        v-if="!['/interview-review', '/hardware-monitor'].includes(route.path)"
        class="history-toggle"
        @click="historyOpen = true"
      >
        <el-icon :size="20"><Clock /></el-icon>历史
      </button>
      <User />
    </div>
  </header>
  <el-drawer
    v-model="historyOpen"
    title="历史记录"
    size="min(390px, 94vw)"
    class="history-drawer"
    append-to-body
  >
    <button type="button" class="new-chat" @click="handleNewChat()">
      <el-icon><Plus /></el-icon>新对话
    </button>
    <label class="search-wrap">
      <el-icon><Search /></el-icon>
      <input
        v-model="keyword"
        type="search"
        placeholder="搜索对话"
        aria-label="搜索对话"
        @input="onSearchInput"
        @focus="onSearchFocus"
      />
    </label>
    <section v-if="keyword.trim() && (searchLoading || searchPanelVisible)">
      <h3>{{ searchLoading ? '搜索中…' : '搜索结果 · ' + searchResultList.length }}</h3>
      <button
        v-for="(row, i) in searchResultList"
        :key="row.sessionId ?? row.id ?? i"
        class="session-item"
        @click="onPickSearchResult(row)"
      >
        <span>{{ row.title || '（无标题）' }}</span>
        <small>{{ formatSessionTime(row.createTime) }}</small>
      </button>
      <p v-if="!searchLoading && !searchResultList.length">暂无匹配会话</p>
    </section>
    <section v-else>
      <h3>最近记录</h3>
      <button
        v-for="s in chatTitlesArray"
        :key="s.sessionId"
        class="session-item"
        :class="{
          active:
            normalizeSessionIdParam(chatStore.currentSessionId) ===
            normalizeSessionIdParam(s.sessionId ?? s.id),
        }"
        @click="handleSelectSession(s)"
      >
        <el-icon><ChatDotSquare /></el-icon><span>{{ s.title }}</span>
      </button>
      <p v-if="!chatTitlesArray.length">暂无对话记录</p>
    </section>
  </el-drawer>
  <main class="app-main"><RouterView /></main>
</template>

<style scoped>
.app-header {
  position: relative;
  z-index: 5;
  height: var(--top-height);
  width: min(1240px, 91%);
  margin: auto;
  display: flex;
  align-items: center;
  justify-content: space-between;
}
nav {
  display: flex;
  position: absolute;
  left: 50%;
  transform: translateX(-50%);
  padding: 5px;
  gap: 2px;
  border-radius: 60px;
}
nav a {
  padding: 10px 24px;
  border-radius: 40px;
  white-space: nowrap;
  font-size: 14px;
  font-weight: 500;
  transition: background-color 0.2s;
}
nav a:hover {
  background: var(--blue-soft);
}
nav .current,
nav .current:hover {
  background: var(--ink);
  color: white;
  box-shadow: 0 3px 9px #16243c12;
}
.tools,
.history-toggle,
.new-chat,
.session-item,
.search-wrap {
  display: flex;
  align-items: center;
  gap: 10px;
}
.tools {
  gap: 18px;
}
.history-toggle {
  font-size: 14px;
  min-height: 40px;
  gap: 6px;
}
.history-toggle:hover {
  color: var(--blue);
}
.app-main {
  width: min(1080px, 91%);
  margin: auto;
}
:global(.history-drawer.el-drawer) {
  border-radius: 26px 0 0 26px;
  background: rgba(250, 252, 255, 0.97);
  --el-drawer-padding-primary: 24px;
}
:global(.history-drawer .el-drawer__header) {
  margin-bottom: 0;
  color: var(--ink);
  font-weight: 600;
}
.new-chat,
.search-wrap {
  width: 100%;
  border-radius: 16px;
  padding: 13px 16px;
  background: white;
  border: 1px solid var(--line);
}
.new-chat {
  justify-content: center;
  background: var(--ink);
  color: white;
  margin-bottom: 14px;
}
.search-wrap:focus-within {
  border-color: var(--blue);
}
input {
  width: 100%;
  min-width: 0;
  background: none;
  border: 0;
  outline: none;
}
h3 {
  font-size: 13px;
  margin: 27px 10px 10px;
  color: var(--muted);
}
.session-item {
  width: 100%;
  padding: 13px 12px;
  text-align: left;
  border-radius: 12px;
}
.session-item span {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.session-item:hover,
.session-item.active {
  color: var(--blue);
  background: var(--blue-soft);
}
small,
p {
  color: var(--muted);
}
p {
  text-align: center;
  margin-top: 36px;
  font-size: 14px;
}
@media (max-width: 900px) {
  nav a {
    padding: 9px 10px;
  }
}
@media (max-width: 660px) {
  .app-header {
    align-items: flex-start;
    padding-top: 16px;
  }
  nav {
    top: 69px;
  }
  nav a {
    padding: 8px clamp(8px, 3vw, 16px);
    font-size: 13px;
  }
  .tools {
    gap: 12px;
  }
}
</style>
