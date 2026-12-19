<script setup>
import { ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Document, Files, List, Search, SwitchButton } from '@element-plus/icons-vue'
import { adminLogin, sections } from '@/router/admin'
import { useAdminStore } from '@/stores/modules/admin'
import adminRequest from '@/utils/adminRequest'

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 知识库后台导航与当前管理员会话
 */
const icons = { documents: Document, chunks: Files, tasks: List, search: Search }
const router = useRouter()
const admin = useAdminStore()
const pending = ref(false)

watch(
  () => admin.token,
  (token) => {
    if (!token) router.replace(adminLogin)
  },
)

async function logout() {
  if (pending.value) return
  pending.value = true
  try {
    await adminRequest.post('/logout')
    admin.clear()
  } catch (error) {
    ElMessage.error(error.message)
  } finally {
    pending.value = false
  }
}
</script>

<template>
  <div v-if="admin.token" class="workspace">
    <header>
      <div class="brand"><img src="@/assets/sideBar-logoimg.jpg" alt="" />Goffer</div>
      <span class="product">知识库管理</span>
      <span class="account">{{ admin.username }}</span>
      <button :disabled="pending" @click="logout">
        <el-icon><SwitchButton /></el-icon>退出登录
      </button>
    </header>
    <nav aria-label="知识库管理">
      <RouterLink v-for="item in sections" :key="item.path" :to="'/admin/knowledge/' + item.path">
        <el-icon><component :is="icons[item.path]" /></el-icon>
        {{ item.title }}
      </RouterLink>
    </nav>
    <main><RouterView /></main>
  </div>
</template>

<style scoped>
.workspace {
  display: grid;
  grid-template-columns: 224px minmax(0, 1fr);
  grid-template-rows: 76px 1fr;
  min-height: 100dvh;
  background: #f6f9fd;
}
header,
button,
a {
  display: flex;
  align-items: center;
}
header {
  grid-column: 1/-1;
  padding: 0 32px;
  background: white;
  border-bottom: 1px solid var(--line);
}
.product {
  border-left: 1px solid var(--line);
  margin-left: 22px;
  padding-left: 22px;
  font-size: 17px;
  font-weight: 600;
}
.account {
  margin-left: auto;
  margin-right: 24px;
  font-weight: 550;
}
button {
  color: var(--muted);
  gap: 7px;
  font-size: 14px;
}
button:hover {
  color: var(--blue);
}
nav {
  background: white;
  border-right: 1px solid var(--line);
  padding: 28px 16px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}
a {
  padding: 13px 18px;
  gap: 12px;
  border-radius: 12px;
  color: #43546c;
  font-weight: 500;
}
a:hover {
  background: #f6f9fd;
}
a.router-link-active {
  background: var(--blue-soft);
  color: var(--blue);
  font-weight: 600;
}
.el-icon {
  font-size: 18px;
}
main {
  padding: clamp(24px, 4vw, 60px);
  width: 100%;
  max-width: 1400px;
  margin: 0 auto;
}
@media (max-width: 740px) {
  .workspace {
    display: block;
  }
  header {
    padding: 0 16px;
    height: 68px;
  }
  .brand {
    font-size: 20px;
  }
  .product {
    display: none;
  }
  .account {
    margin-right: 14px;
  }
  nav {
    flex-direction: row;
    justify-content: space-evenly;
    padding: 8px 4px;
    border-bottom: 1px solid var(--line);
    gap: 0;
  }
  a {
    flex-direction: column;
    padding: 9px 0;
    flex: 1;
    gap: 5px;
    font-size: 13px;
  }
  main {
    padding: 26px 16px;
  }
}
</style>
