import { ref } from 'vue'
import { defineStore } from 'pinia'

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 管理端会话，仅在当前标签页保存令牌
 */
export const useAdminStore = defineStore('admin', () => {
  const storageKey = 'goffer.admin.token'
  const token = ref(sessionStorage.getItem(storageKey) || '')
  const username = ref('')

  let expiryTimer

  function restore(info) {
    username.value = info.username
    clearTimeout(expiryTimer)
    expiryTimer = setTimeout(clear, Math.max(0, info.expiresAt - Date.now()))
  }

  function signIn(session) {
    sessionStorage.setItem(storageKey, session.token)
    token.value = session.token
    username.value = session.username
  }

  function clear() {
    clearTimeout(expiryTimer)
    sessionStorage.removeItem(storageKey)
    token.value = ''
    username.value = ''
  }

  return { token, username, signIn, restore, clear }
})
