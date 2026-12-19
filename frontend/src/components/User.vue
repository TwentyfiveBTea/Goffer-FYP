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
  return u && String(u).trim() ? String(u).trim() : 'Goffer 用户'
})
const email = computed(() => {
  const e = userEmailRef.value
  return e && String(e).trim() ? String(e).trim() : ''
})
const emailDisplay = computed(() => email.value || '添加邮箱')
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
  <div class="user" @keydown.esc="isVisible = false">
    <button
      type="button"
      class="profile-trigger"
      aria-label="个人信息"
      :aria-expanded="isVisible"
      @click.stop="handleUserInformation"
    >
      <img v-if="imgUrl" :src="imgUrl" alt="" />
      <span v-else>{{ username.slice(0, 1).toUpperCase() }}</span>
    </button>
    <div
      class="userInformation glass"
      v-show="isVisible"
      ref="userInfo"
      @click.stop="handleInnerClick"
    >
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
            src="@/assets/user.png"
            alt="头像"
            @click.stop="openAvatarPicker"
          />
        </el-upload>
        <div class="userName">{{ username }}</div>
        <div class="userEmail" @click.stop="reviseEmail">{{ emailDisplay }}</div>
        <div class="userInfoRevise">
          <button class="reviseName" @click="reviseName">
            <img src="@/assets/reviseName.png" />修改用户名
          </button>
          <button class="reviseAvatar" @click.stop="openAvatarPicker">
            <img src="@/assets/reviseAvatar.png" />修改头像
          </button>
          <button class="reviseEmail" @click.stop="reviseEmail">
            <img src="@/assets/email.png" />修改邮箱
          </button>
        </div>
        <button class="logOut" @click.stop="logOut">
          <img src="@/assets/logOut.png" />退出登录
        </button>
        <p>隐私权政策 · 服务条款</p>
      </div>
      <el-dialog
        v-model="emailDialogVisible"
        title="修改邮箱"
        width="400px"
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
<style scoped>
.user {
  position: relative;
}
.profile-trigger,
.profile-trigger img {
  display: grid;
  place-items: center;
  width: 40px;
  height: 40px;
  border-radius: 50%;
  object-fit: cover;
}
.profile-trigger {
  background: linear-gradient(135deg, #cfe8ff, #ece4ff);
  color: #294965;
  font-weight: 600;
  box-shadow:
    inset 0 1px 2px white,
    0 0 0 1px var(--line);
}
.userInformation {
  position: absolute;
  top: 54px;
  right: 0;
  width: min(288px, 90vw);
  border-radius: 26px;
  padding: 22px 14px 14px;
  background-color: #fffffff2;
  max-height: calc(100dvh - 90px);
  overflow: auto;
}
.content-wrapper {
  text-align: center;
}
.avatar {
  width: 58px;
  height: 58px;
  object-fit: cover;
  border-radius: 50%;
  display: block;
}
.userName {
  font-size: 18px;
  font-weight: 600;
  margin-top: 10px;
  overflow-wrap: anywhere;
}
.userEmail {
  font-size: 13px;
  color: var(--muted);
  overflow-wrap: anywhere;
  cursor: pointer;
}
.userInfoRevise {
  border-block: 1px solid var(--line);
  padding: 8px 0;
  margin: 18px 0 8px;
}
.userInformation button {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 14px;
  border-radius: 13px;
  font-size: 14px;
}
.userInformation button:hover {
  background: var(--blue-soft);
}
.userInformation button img {
  width: 19px;
  height: 19px;
  object-fit: contain;
}
.logOut {
  color: #c12835;
}
p {
  font-size: 12px;
  color: var(--muted);
  margin-top: 10px;
}
.field {
  margin: 12px 0 16px;
}
.field label {
  display: block;
  margin-bottom: 6px;
}
.email-code-row {
  display: flex;
  gap: 8px;
}
.field :deep(.el-input__wrapper),
.field .el-button {
  min-height: 42px;
}
@media (max-width: 660px) {
  .profile-trigger,
  .profile-trigger img {
    width: 36px;
    height: 36px;
  }
}
</style>
