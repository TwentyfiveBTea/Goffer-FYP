<script setup>
import { RouterView } from 'vue-router'
import { useUserStore } from '@/stores/modules/user'
import { currentUsername } from '@/apis/user'

const user = useUserStore()
const token = user.token
// 兼容旧版只存令牌和邮箱的登录状态，避免覆盖切换账号或改名后的值。
if (token && !user.username && !location.pathname.startsWith('/admin')) {
  currentUsername()
    .then(({ data }) => {
      if (token === user.token && !user.username) user.setUsername(data.data)
    })
    .catch(() => console.warn('未能加载当前用户昵称'))
}
</script>

<template>
  <RouterView />
</template>

<style scoped></style>
