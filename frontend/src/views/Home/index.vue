<script setup>
import { getAllChatTitles, getChatHistory } from '@/apis/chat'
import router from '@/router'
import { useChatStore } from '@/stores/modules/chat'
import { normalizeSessionIdParam } from '@/utils/sessionId'
import { ChatDotSquare, Plus, Search } from '@element-plus/icons-vue'
import { onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
const route = useRoute()
const chatStore = useChatStore()
const keyword = ref('')
const chatTitlesArray = ref([])
function handleNewChat() {
  chatStore.createSession('新对话')
  router.push('/mock-interview')
}
function handleSearchWrap() {}
function handleSelectSession(s) {
  const sid = normalizeSessionIdParam(s.sessionId ?? s.id)
  chatStore.currentSessionId = sid
  localStorage.setItem('currentSessionId', sid)
  router.push({
    name: 'historyDialog',
    params: { id: sid },
  })
}

// 左侧「最近记录」：非面试表现回顾页拉取 getAllChatTitles（/goffer/get-title）
async function fetchChatTitles() {
  if (route.path === '/interview-review') return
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
onMounted(() => {
  fetchChatTitles()
  const buttons = document.querySelectorAll('.sidebar-actions button')
  watch(
    () => route.path,
    (newPath) => {
      fetchChatTitles()
      if (newPath === '/') {
        buttons.forEach((btn) => btn.classList.remove('selected'))
      }
    },
  )
})
</script>

<template>
  <el-row class="home-page">
    <el-col class="sideBar" :span="5">
      <!-- 面试表现回顾：侧栏 Logo/标题/新对话/搜索 均不展示（与「最近记录」一致） -->
      <div v-if="route.path !== '/interview-review'" class="sideBarHeader">
        <img src="@/assets/sideBar-logoimg.jpg" alt="Logo" />
        <h1>Goffer</h1>
      </div>
      <div v-if="route.path !== '/interview-review'" class="sidebar-actions">
        <button type="button" class="btn-new-chat" @click="handleNewChat">
          <Plus class="icon-plus" style="width: 1em; height: 1em" />
          <span class="newChat">新对话</span>
        </button>

        <div class="search-wrap" @click.stop="handleSearchWrap">
          <Search class="icon-search" style="width: 1em; height: 1em" />
          <!-- @input="searchChatHistory(keyword)" -->
          <input
            v-model="keyword"
            type="text"
            class="search-input"
            placeholder="搜索对话"
            @input="onSearchInput"
            @focus="onSearchFocus"
          />

          <div v-show="searchPanelVisible && keyword.trim()" class="search-results-panel">
            <div class="search-results-header">
              <span v-if="searchLoading">搜索中…</span>
              <span v-else>
                {{ searchResultList.length }} 条与「{{ keyword.trim() }}」相符的搜索结果
              </span>
            </div>
            <ul class="search-results-list">
              <li
                v-for="(row, idx) in searchResultList"
                :key="row.sessionId ?? row.id ?? idx"
                class="search-result-row"
                @click="onPickSearchResult(row)"
              >
                <span class="search-result-snippet">{{ row.title || '（无标题）' }}</span>
                <span class="search-result-time">{{ formatSessionTime(row.createTime) }}</span>
              </li>
              <li
                v-if="!searchLoading && searchResultList.length === 0"
                class="search-result-empty"
              >
                暂无匹配会话
              </li>
            </ul>
          </div>
        </div>
      </div>
      <!-- 面试表现回顾页不展示侧栏「最近记录」（与搜索区一致，避免第二张侧栏图内容出现） -->
      <div v-if="route.path !== '/interview-review'" class="recent-section">
        <h3 class="recent-title">最近记录</h3>
        <ul class="session-list">
          <li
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
            <ChatDotSquare style="width: 1em; height: 1em; margin-left: 10px" />
            <span class="session-title">{{ s.title }}</span>
          </li>
        </ul>
      </div>
    </el-col>
    <el-col class="chatArea" :span="17" :offset="2">
      <router-view />
    </el-col>
  </el-row>
</template>
<style lang="less" scoped>
a {
  text-decoration: none;
}
li {
  list-style: none;
}
.home-page {
  margin: 0 auto;
  min-height: 100vh;
  max-width: 1200px;
  overflow: hidden;
  .sideBar {
    position: relative;
    background-color: rgba(249, 250, 251);
    height: 100%;
    .sideBarHeader {
      display: flex;
      width: 100%;
      height: 100px;
      img {
        margin: 20px;
        width: 40px;
        height: 40px;
        border-radius: 50%;
      }
      h1 {
        position: relative;
        top: -5px;
        text-shadow: 2px 2px 4px rgba(0, 0, 0, 0.3);
      }
    }
    .sidebar-actions {
      width: 100%;
      // height: 150px;

      .btn-new-chat {
        display: flex;
        align-items: center;
        padding-left: 20px;
        margin-left: 10px;
        width: 90%;
        height: 50px;
        border-radius: 10px;
        border: 1px solid gainsboro;
        background-color: #fff;
        .newChat {
          color: rgba(130, 130, 130);
          margin-left: 10px;
          font-size: 14px;
        }
      }

      .btn-new-chat:hover {
        background-color: black;
        color: white;
        cursor: pointer;
      }

      .search-wrap {
        position: relative;
        margin-left: 10px;
        margin-top: 20px;
        width: 90%;
        height: 50px;
        background-color: #fff;
        border: 1px solid gainsboro;
        border-radius: 10px;
        .icon-search {
          position: absolute;
          left: 15px;
          top: 50%;
          transform: translateY(-50%);
        }
        .search-input {
          position: absolute;
          left: 40px;
          top: 0px;
          width: 240px;
          height: 100%;
          border: none;
          outline: none;
          background-color: transparent;
        }

        .search-results-panel {
          position: absolute;
          left: 0;
          top: calc(100% + 6px);
          width: 320px;
          max-height: 360px;
          z-index: 300;
          background: #fff;
          border: 1px solid #e5e7eb;
          border-radius: 10px;
          box-shadow: 0 8px 24px rgba(0, 0, 0, 0.12);
          overflow: hidden;
          display: flex;
          flex-direction: column;
        }
        .search-results-header {
          padding: 10px 12px;
          font-size: 13px;
          color: #6b7280;
          border-bottom: 1px solid #f3f4f6;
          flex-shrink: 0;
        }
        .search-results-list {
          margin: 0;
          padding: 0;
          list-style: none;
          overflow-y: auto;
          max-height: 300px;
        }
        .search-result-row {
          display: flex;
          align-items: flex-start;
          justify-content: space-between;
          gap: 12px;
          padding: 10px 12px;
          cursor: pointer;
          border-bottom: 1px solid #f9fafb;
          &:hover {
            background: #f9fafb;
          }
        }
        .search-result-snippet {
          flex: 1;
          min-width: 0;
          font-size: 14px;
          color: #111827;
          overflow: hidden;
          text-overflow: ellipsis;
          display: -webkit-box;
          -webkit-line-clamp: 2;
          line-clamp: 2;
          -webkit-box-orient: vertical;
        }
        .search-result-time {
          flex-shrink: 0;
          font-size: 12px;
          color: #9ca3af;
          white-space: nowrap;
        }
        .search-result-empty {
          padding: 16px 12px;
          font-size: 13px;
          color: #9ca3af;
          text-align: center;
        }
      }

      button.selected {
        background-color: black;
        color: white;
      }
    }
    .recent-section {
      width: 100%;
      .recent-title {
        margin-left: 20px;
        margin-top: 20px;
        font-size: 16px;
        color: rgba(130, 130, 130);
      }
      .session-list {
        width: 100%;
        height: 250px;
        overflow: auto;
        li {
          position: relative;
          left: -20px;
          margin-top: 10px;
          height: 40px;
          cursor: pointer;

          span {
            padding-left: 10px;
            font-size: 16px;
            color: black;
          }
        }
      }
      .session-list::-webkit-scrollbar {
        width: 2px; /* 滚动条的宽度 */
        height: 2px; /* 水平滚动条的高度 */
        background-color: transparent; /* 使背景透明 */
      }

      .session-list::-webkit-scrollbar-track {
        background-color: transparent; /* 使轨道背景透明 */
      }
    }
  }

  .chatArea {
    height: 100%;
  }
}
</style>
