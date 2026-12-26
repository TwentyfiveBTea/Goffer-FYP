<script setup>
import InfinityRibbon from '@/components/InfinityRibbon.vue'
import { ref } from 'vue'
import router from '@/router'
import { ElForm, ElInput, ElButton, ElMessage } from 'element-plus'
import { getCode, authenticateUser } from '@/apis/user'
import { useUserStore } from '@/stores/modules/user'

const userStore = useUserStore()
const form = ref(null)
const formModel = ref({
  email: '',
  code: '',
})
const rules = {
  email: [
    { required: true, message: '请输入邮箱地址', trigger: 'blur' },
    { type: 'email', message: '请输入正确的邮箱格式', trigger: ['blur', 'change'] },
    {
      pattern: /^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}$/,
      message: '邮箱格式不正确',
      trigger: ['blur', 'change'],
    },
  ],
  code: [
    { required: true, message: '请输入验证码', trigger: 'blur' },
    { pattern: /^\d{6}$/, message: '验证码必须是6位数字', trigger: ['blur', 'change'] },
  ],
}

const countdown = ref(0)
const isSending = ref(false)
const startSendCodeCountdown = () => {
  countdown.value = 60
  isSending.value = true
  const timer = setInterval(() => {
    if (countdown.value > 0) {
      countdown.value--
    } else {
      clearInterval(timer)
      isSending.value = false
    }
  }, 1000)
}

const getCodeNum = async () => {
  await form.value.validateField('email')
  try {
    await getCode({
      email: formModel.value.email,
      token: userStore.token || undefined,
    })
    ElMessage.success('验证码已发送，请检查邮箱')
    startSendCodeCountdown()
  } catch (error) {
    console.error('获取验证码失败:', error)
    ElMessage.error(error.response?.data?.message || '验证码发送失败，请稍后再试')
  }
}

//登录/注册
const dologin = async () => {
  await form.value.validate()
  try {
    // const currentToken = userStore.token
    const response = await authenticateUser({
      email: formModel.value.email,
      emailCode: formModel.value.code,
    })
    if (response.data.token) {
      userStore.setUsername(response.data.username || '')
      userStore.setToken(response.data.token)
    }
    const loginEmail = String(formModel.value.email || '').trim()
    if (loginEmail) {
      userStore.setUserEmail(loginEmail)
    }
    ElMessage.success('登录/注册成功')
    router.push('/')
  } catch (error) {
    console.error('登录/注册失败:', error)
    ElMessage.error(error.response?.data?.message || '登录/注册失败，请重试')
  }
}
</script>

<template>
  <main class="login">
    <div class="brand"><img src="@/assets/sideBar-logoimg.jpg" alt="" />Goffer</div>
    <InfinityRibbon />
    <h1>登录或注册 Goffer</h1>
    <p>用邮箱验证码开启你的 AI 模拟面试</p>
    <el-form class="form" :model="formModel" ref="form" :rules="rules">
      <el-form-item prop="email">
        <el-input
          v-model="formModel.email"
          type="email"
          autocomplete="email"
          aria-label="邮箱地址"
          placeholder="邮箱地址"
          required
        />
      </el-form-item>
      <el-form-item prop="code">
        <el-input
          v-model="formModel.code"
          autocomplete="one-time-code"
          inputmode="numeric"
          aria-label="邮箱验证码"
          placeholder="6 位验证码"
          required
        >
          <template #suffix>
            <el-button
              link
              type="primary"
              class="getcode"
              :disabled="isSending || countdown > 0"
              @click="getCodeNum"
            >
              {{ countdown > 0 ? countdown + 's 后重试' : '获取验证码' }}
            </el-button>
          </template>
        </el-input>
      </el-form-item>
      <el-button @click="dologin" class="action-primary login-register">登录 / 注册</el-button>
    </el-form>
    <footer><a href="#">服务条款</a><a href="#">隐私政策</a><span>© Goffer</span></footer>
  </main>
</template>
<style scoped>
.login {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-direction: column;
  min-height: 100dvh;
  padding: 90px 5% 80px;
  position: relative;
}
.brand {
  position: absolute;
  top: 26px;
  left: max(4.5%, (100% - 1240px)/2);
}
.ribbon {
  max-width: min(345px, 42vh);
  margin-bottom: 22px;
}
h1 {
  font-size: clamp(28px, 3.3vw, 40px);
  letter-spacing: -0.04em;
}
p {
  margin: 12px 0 30px;
  color: var(--muted);
  text-align: center;
}
.form {
  width: min(100%, 395px);
}
.el-form-item {
  margin-bottom: 24px;
}
:deep(.el-input__wrapper) {
  padding: 0 18px;
  border-radius: 17px;
  background: var(--surface);
  box-shadow:
    inset 0 0 0 1px #cdd9eb,
    var(--shadow);
}
:deep(.el-input__wrapper.is-focus) {
  box-shadow:
    inset 0 0 0 1px var(--blue),
    0 0 0 4px #0675eb0f;
}
:deep(.el-input__inner) {
  height: 56px;
  font-size: 16px;
}
:deep(.el-form-item__error) {
  padding-left: 12px;
}
.getcode {
  font-size: 14px;
}
.login-register {
  width: 100%;
  margin-top: 4px;
}
footer {
  position: absolute;
  bottom: 24px;
  color: var(--muted);
  display: flex;
  gap: 18px;
  font-size: 13px;
}
footer a:hover {
  color: var(--blue);
}
</style>
