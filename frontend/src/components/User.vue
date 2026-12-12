<script setup>
import { ElMessageBox, ElMessage } from 'element-plus'
import { ref, computed, onMounted, onBeforeUnmount } from 'vue'
import { storeToRefs } from 'pinia'
import { useRouter } from 'vue-router'
import { updateUsername, updateAvatar, updateEmail, exitLogin, getCode } from '@/apis/user'
import { useUserStore } from '@/stores/modules/user'

const isVisible = ref(false)
const userInfo = ref(null)
const imgUrl = ref(null)
const uploadRef = ref('')
const router = useRouter()
const userStore = useUserStore()
const { userEmail: userEmailRef } = storeToRefs(userStore)
/** 与登录页一致：展示已持久化的登录邮箱；无则占位提示 */
const username = computed(() => {
  const u = userStore.username
  return u && String(u).trim() ? String(u).trim() : 'Alex Chen'
})
const email = computed(() => {
  const e = userEmailRef.value
  return e && String(e).trim() ? String(e).trim() : ''
})
const emailDisplay = computed(() => email.value || 'alex.chen@examle.com')
const emailDialogVisible = ref(false)
const emailFormNew = ref('')
const emailFormCode = ref('')
const emailCodeCountdown = ref(0)
const emailCodeSending = ref(false)
let emailCodeTimer = null

const startEmailCodeCountdown = () => {
  emailCodeCountdown.value = 60
  emailCodeSending.value = true
  if (emailCodeTimer) clearInterval(emailCodeTimer)
  emailCodeTimer = setInterval(() => {
    if (emailCodeCountdown.value > 0) {
      emailCodeCountdown.value -= 1
    } else {
      clearInterval(emailCodeTimer)
      emailCodeTimer = null
      emailCodeSending.value = false
    }
  }, 1000)
}

/** 向新邮箱发送验证码（需先填写有效新邮箱） */
const sendEmailChangeCode = async () => {
  const newAddr = emailFormNew.value.trim()
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(newAddr)) {
    ElMessage.warning('请先填写有效的新邮箱地址')
    return
  }
  if (newAddr === email.value) {
    ElMessage.warning('新邮箱不能与当前邮箱相同')
    return
  }
  try {
    await getCode({
      email: newAddr,
      token: userStore.token || undefined,
    })
    ElMessage.success('验证码已发送，请查看新邮箱')
    startEmailCodeCountdown()
  } catch (error) {
    console.error('发送邮箱验证码失败:', error)
    ElMessage.error(error.response?.data?.message || '验证码发送失败，请稍后再试')
  }
}

const handleUserInformation = () => {
  isVisible.value = !isVisible.value
}
const handleInnerClick = (e) => {
  e.stopPropagation()
}
const hiddenUserInfo = (e) => {
  if (userInfo.value && !userInfo.value.contains(e.target)) {
    isVisible.value = false
  }
}
//上传头像
const onSelectFile = async (uploadFile) => {
  if (!uploadFile?.raw) return
  const reader = new FileReader()
  reader.readAsDataURL(uploadFile.raw)
  reader.onload = () => {
    imgUrl.value = reader.result
  }
  try {
    await updateAvatar(uploadFile.raw)
    alert('头像修改成功')
  } catch (error) {
    console.error('头像修改失败:', error)
    alert('头像修改失败，请稍后再试')
  }
}

const openAvatarPicker = () => {
  const input = uploadRef.value?.$el?.querySelector('input[type="file"]')
  input?.click()
}
//修改用户名
const reviseName = () => {
  ElMessageBox.prompt('请输入新的用户名', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    inputValue: '',
    inputPattern: /^\S{2,20}$/, // 用户名验证规则
    inputErrorMessage: '用户名需为2-20个非空白字符',
  })
    .then(async ({ value }) => {
      await updateUsername({ username: value })
      userStore.setUsername(value)
      console.log('用户名修改成功')
      console.log('Updated username in store:', userStore.username)
    })
    .catch(() => {
      // 用户取消操作
      alert('修改用户名失败')
    })
}
//修改邮箱
const reviseEmail = () => {
  emailFormNew.value = ''
  emailFormCode.value = ''
  if (emailCodeTimer) {
    clearInterval(emailCodeTimer)
    emailCodeTimer = null
  }
  emailCodeCountdown.value = 0
  emailCodeSending.value = false
  emailDialogVisible.value = true
}

const submitEmailRevise = async () => {
  const newAddr = emailFormNew.value.trim()
  const newEmailCode = emailFormCode.value.trim()
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(newAddr)) {
    ElMessage.warning('请输入有效的邮箱地址')
    return
  }
  if (!newEmailCode) {
    ElMessage.warning('请输入邮箱验证码')
    return
  }
  if (!/^\d{6}$/.test(newEmailCode)) {
    ElMessage.warning('验证码需为 6 位数字')
    return
  }
  if (newAddr === email.value) {
    ElMessage.warning('新邮箱不能与当前邮箱相同')
    return
  }
  try {
    await updateEmail({ email: newAddr, emailCode: newEmailCode })
    console.log(newAddr, newEmailCode)
    emailFormCode.value = ''
    emailDialogVisible.value = false
    userStore.setUserEmail(newAddr)
    await ElMessageBox.alert('邮箱修改成功', '提示', {
      confirmButtonText: '确定',
      type: 'success',
    })
  } catch (error) {
    console.error('修改邮箱失败:', error)
    const msg =
      error?.response?.data?.message ||
      (error && typeof error === 'object' && !error.response && error.message) ||
      '验证码错误或修改失败，请重试'
    await ElMessageBox.alert(msg, '提示', {
      confirmButtonText: '确定',
      type: 'error',
    })
  }
}
//退出登录
const logOut = async () => {
  try {
    await ElMessageBox.confirm('确定要退出登录吗？', '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning',
    })
  } catch {
    return
  }
  try {
    await exitLogin()
  } catch (error) {
    console.error('退出登录接口失败:', error)
    ElMessage.warning('服务端退出失败，已清除本地登录状态')
  } finally {
    userStore.removeToken()
    userStore.clearUserProfile()
    isVisible.value = false
    router.replace('/login')
  }
}
onMounted(() => {
  document.addEventListener('click', hiddenUserInfo)
})
onBeforeUnmount(() => {
  document.removeEventListener('click', hiddenUserInfo) // 避免内存泄漏
  if (emailCodeTimer) clearInterval(emailCodeTimer)
})
</script>
<template>
  <div class="user">
    <img src="/src/assets/user.png" @click.stop="handleUserInformation" />
    <div class="userInformation" v-show="isVisible" ref="userInfo" @click.stop="handleInnerClick">
      <div class="content-wrapper">
        <el-upload
          ref="uploadRef"
          :auto-upload="false"
          class="avatar-uploader"
          :show-file-list="false"
          :on-change="onSelectFile"
        >
          <img
            v-if="imgUrl"
            :src="imgUrl"
            class="avatar"
            alt="头像"
            @click.stop="openAvatarPicker"
          />
          <img
            v-else
            class="avatar"
            src="/src/assets/user.png"
            alt="头像"
            @click.stop="openAvatarPicker"
          />
        </el-upload>
        <div class="userName">{{ username }}</div>
        <div class="userEmail" @click.stop="reviseEmail">{{ emailDisplay }}</div>
        <div class="userInfoRevise">
          <button class="reviseName" @click="reviseName">
            <img src="/src/assets/reviseName.png" />修改用户名
          </button>
          <button class="reviseAvatar" @click.stop="openAvatarPicker">
            <img src="/src/assets/reviseAvatar.png" />修改头像
          </button>
          <button class="reviseEmail" @click.stop="reviseEmail">
            <img src="/src/assets/email.png" />修改邮箱
          </button>
        </div>
        <button class="logOut" @click.stop="logOut">
          <img src="/src/assets/logOut.png" />退出登录
        </button>
        <p>隐私权政策 · 服务条款</p>
      </div>
      <el-dialog
        v-model="emailDialogVisible"
        title="修改邮箱"
        width="320px"
        class="email-revise-dialog"
        append-to-body
        destroy-on-close
      >
        <div class="email-revise-form">
          <div class="field">
            <label>请输入新的邮箱地址</label>
            <el-input v-model="emailFormNew" placeholder="新邮箱" clearable />
          </div>
          <div class="field">
            <label>邮箱验证码</label>
            <div class="email-code-row">
              <el-input
                v-model="emailFormCode"
                placeholder="请输入 6 位验证码"
                maxlength="6"
                clearable
              />
              <el-button
                :disabled="emailCodeSending || emailCodeCountdown > 0"
                @click="sendEmailChangeCode"
              >
                {{ emailCodeCountdown > 0 ? `${emailCodeCountdown}s 后重试` : '获取验证码' }}
              </el-button>
            </div>
          </div>
        </div>
        <template #footer>
          <el-button @click="emailDialogVisible = false">取消</el-button>
          <el-button type="primary" @click="submitEmailRevise">确定</el-button>
        </template>
      </el-dialog>
    </div>
  </div>
</template>
<style lang="less" scoped>
* {
  padding: 0;
  margin: 0;
}
.user {
  position: relative;
  width: 50px;
  height: 50px;

  img {
    width: 50px;
    height: 50px;
    border-radius: 50%;
  }
  .userInformation {
    position: absolute;
    top: 65px;
    left: -200px;
    width: 240px;
    min-height: 400px;
    overflow: visible;
    border-radius: 20px;
    border: 1px solid gainsboro;
    background-color: #fff;
    z-index: 100;
    .avatar-uploader {
      :deep(.avatar) {
        margin-left: 90px;
        margin-top: 30px;
        width: 60px;
        height: 60px;
        border-radius: 50%;
        display: block;
      }
    }
    .userName {
      display: flex;
      justify-content: center;
      width: 100%;
      height: 40px;
      font-weight: 700;
      align-items: center;
    }
    .userEmail {
      display: flex;
      justify-content: center;
      align-items: center;
      color: gray;
      font-size: 14px;
      cursor: pointer;
    }
    .userInfoRevise {
      margin-top: 30px;
      width: 100%;
      height: 120px;
      border-top: 0.5px solid rgb(184, 181, 181);

      button {
        display: flex;
        align-items: center;
        width: 100%;
        height: 40px;
        border: none;
        background-color: #fff;
        color: rgb(48, 48, 48);
        cursor: pointer;
        img {
          margin-right: 10px;
          width: 20px;
          height: 20px;
        }
      }
    }
  }
  .logOut {
    display: flex;
    justify-content: center;
    align-items: center;
    width: 100%;
    height: 80px;
    background-color: rgb(248, 250, 252);
    color: rgb(207, 45, 48);
    font-weight: 500;
    border: none;
    cursor: pointer;
    padding: 0;
    img {
      width: 20px;
      height: 20px;
    }
  }
  p {
    display: flex;
    align-items: center;
    justify-content: center;
    color: rgb(143, 142, 142);
    font-size: 10px;
  }
}

.email-revise-form {
  display: flex;
  flex-direction: column;
  gap: 16px;
  .field {
    display: flex;
    flex-direction: column;
    gap: 6px;
    label {
      font-size: 13px;
      color: #606266;
    }
  }
  .email-code-row {
    display: flex;
    gap: 8px;
    align-items: center;
    :deep(.el-input) {
      flex: 1;
      min-width: 0;
    }
  }
}
</style>
