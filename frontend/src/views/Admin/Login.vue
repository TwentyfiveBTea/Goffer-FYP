<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { Lock, User } from '@element-plus/icons-vue'
import InfinityRibbon from '@/components/InfinityRibbon.vue'
import { adminHome } from '@/router/admin'
import { useAdminStore } from '@/stores/modules/admin'
import adminRequest from '@/utils/adminRequest'

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 知识库管理员登录页
 */
const router = useRouter()
const admin = useAdminStore()
const username = ref('')
const password = ref('')
const pending = ref(false)
const error = ref('')

async function login() {
  if (pending.value) return
  if (!username.value || !password.value.trim()) {
    error.value = '请输入管理员账号和密码'
    return
  }
  pending.value = true
  error.value = ''
  try {
    const session = await adminRequest.post('/login', {
      username: username.value,
      password: password.value,
    })
    admin.signIn(session)
    password.value = ''
    await router.replace(adminHome)
  } catch (ex) {
    error.value = ex.message
  } finally {
    pending.value = false
  }
}
</script>

<template>
  <main class="login">
    <div class="brand"><img src="@/assets/sideBar-logoimg.jpg" alt="" />Goffer</div>
    <InfinityRibbon />
    <h1>知识库管理</h1>
    <p>使用管理员账号登录 Goffer</p>
    <form @submit.prevent="login">
      <el-input
        v-model.trim="username"
        autocomplete="username"
        maxlength="64"
        aria-label="管理员账号"
        placeholder="管理员账号"
        :prefix-icon="User"
      />
      <el-input
        v-model="password"
        type="password"
        autocomplete="current-password"
        maxlength="128"
        aria-label="密码"
        placeholder="密码"
        :prefix-icon="Lock"
        show-password
      />
      <div role="alert">{{ error }}</div>
      <el-button native-type="submit" class="action-primary" :loading="pending">登录</el-button>
    </form>
  </main>
</template>

<style scoped>
.login {
  min-height: 100dvh;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 96px 6% 76px;
}
.brand {
  position: absolute;
  top: 26px;
  left: max(4.5%, (100% - 1240px)/2);
}
.ribbon {
  max-width: min(320px, 40vh);
  margin-bottom: 20px;
}
h1 {
  font-size: clamp(28px, 3.3vw, 40px);
}
p {
  margin: 12px 0 30px;
  color: var(--muted);
}
form {
  width: min(100%, 390px);
}
.el-input {
  font-size: 16px;
  --el-input-height: 52px;
}
.el-input + .el-input {
  margin-top: 16px;
}
:deep(.el-input__wrapper) {
  padding: 0 18px;
  border-radius: 15px;
}
[role='alert'] {
  min-height: 36px;
  padding: 6px 2px;
  color: #b42318;
  font-size: 14px;
}
.action-primary {
  width: 100%;
}
</style>
