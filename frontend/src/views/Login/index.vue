<script setup>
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
  <div class="app">
    <div class="page-wrapper">
      <!-- 顶部 Logo 和标语 -->
      <h1 class="logo">Goffer</h1>
      <div class="tagline">Go for it, get the Offer!</div>
      <!-- 标题区 -->
      <div class="title">登录 / 注册</div>
      <div class="subtitle">使用你的邮箱账号登录或注册 Goffer AI</div>
      <!-- 表单 -->
      <el-form class="form" :model="formModel" ref="form" :rules="rules">
        <el-form-item prop="email">
          <!-- 邮箱 -->
          <el-input
            v-model="formModel.email"
            size="large"
            style="height: 60px; border-radius: 10px"
            placeholder="name@company.com"
            required
          />
        </el-form-item>
        <!-- 验证码   -->
        <el-form-item prop="code">
          <el-input
            v-model="formModel.code"
            size="large"
            style="height: 60px; border-radius: 10px; margin-top: 20px"
            placeholder="请输入验证码"
            required
          />
        </el-form-item>
        <el-button
          type="default"
          class="getcode"
          :disabled="isSending || countdown > 0"
          @click="getCodeNum"
        >
          <span v-if="countdown > 0"> {{ countdown }}s 后重试 </span>
          <span v-else> 获取验证码 </span>
        </el-button>

        <!-- 登录 / 注册 按钮 -->
        <el-button @click="dologin" class="login-register"> 登录 / 注册 </el-button>
      </el-form>
      <!-- 底部链接 -->
      <div class="footer">
        <div class="footer-links">
          <a href="#">服务条款</a>
          <a href="#">隐私政策</a>
        </div>
        <div class="copyright">© 2024 Mobius AI Interview Assistant. All rights reserved.</div>
      </div>
    </div>
  </div>
</template>

<style lang="less" scoped>
:deep(.el-input__wrapper) {
  border: 1px solid #0c0c0c;
}
:deep(.el-input__wrapper.is-focus) {
  border: 2px solid #0c0c0c;
  box-shadow: 0 0 0 1px #0c0c0c10;
}
* {
  box-sizing: border-box;
  margin: 0;
  padding: 0;
}
.app {
  display: flex;
  align-items: center;
  min-height: 100vh;
}
.page-wrapper {
  position: relative;
  margin: 0 auto;
  width: 500px;
  height: 700px;
}
.logo {
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 72px;
  font-weight: bold;
  letter-spacing: 0.02em;
  margin-bottom: 4px;
  text-shadow: 2px 2px 4px rgba(0, 0, 0, 0.3);
}
.tagline {
  display: flex;
  justify-content: center;
  align-items: center;
  font-size: 18px;
  color: rgba(170, 176, 186);
}
.title {
  display: flex;
  justify-content: center;
  align-items: center;
  font-size: 28px;
  font-weight: 600;
  margin-top: 40px;
}
.subtitle {
  display: flex;
  justify-content: center;
  align-items: center;
  margin-top: 10px;
  font-size: 16px;
  color: rgba(125, 125, 125);
}

.form {
  position: relative;
  margin-top: 30px;
  display: flex;
  flex-direction: column;

  .getcode {
    position: absolute;
    right: 30px;
    top: 95px;
    font-size: 16px;
    color: black;
    cursor: pointer;
  }
  :deep(.getcode) {
    background: none;
    border: none;
  }

  .login-register {
    margin-top: 20px;
    display: flex;
    justify-content: center;
    align-items: center;
    width: 100%;
    height: 60px;
    border-radius: 20px;
    background-color: #0c0c0c;
    color: white;
    font-size: 16px;
  }
}
.footer {
  position: absolute;
  bottom: 20px;
  left: 50px;
  .footer-links {
    display: flex;
    justify-content: center;
    align-items: center;
    a {
      margin-right: 20px;
      color: rgba(170, 176, 186);
      text-decoration: none;
      font-size: 14px;
    }
  }
  .copyright {
    color: rgba(170, 176, 186);
    font-size: 14px;
  }
}
</style>
