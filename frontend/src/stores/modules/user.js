import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

export const useUserStore = defineStore(
  'user',
  () => {
    const token = ref(localStorage.getItem('authToken') || '')
    const setToken = (newToken) => {
      token.value = newToken
      localStorage.setItem('authToken', newToken)
    }
    const removeToken = () => {
      token.value = ''
      localStorage.removeItem('authToken')
    }
    /** 退出登录时清空本地展示用用户信息（与 token 一并清理） */
    const clearUserProfile = () => {
      username.value = ''
      userEmail.value = ''
      localStorage.removeItem('username')
      localStorage.removeItem('userEmail')
    }
    const username = ref('')
    const setUsername = (newUsername) => {
      username.value = newUsername
      localStorage.setItem('username', newUsername)
    }
    const userEmail = ref('')
    const setUserEmail = (newEmail) => {
      userEmail.value = newEmail
      localStorage.setItem('userEmail', newEmail)
    }
    return {
      token,
      setToken,
      removeToken,
      clearUserProfile,
      username,
      displayName: computed(() => username.value?.trim() || 'Goffer 用户'),
      setUsername,
      userEmail,
      setUserEmail,
    }
  },
  {
    persist: true, // 开启持久化
  },
)
