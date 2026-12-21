import { ElMessage } from 'element-plus'
import { useAdminStore } from '@/stores/modules/admin'
import adminRequest from '@/utils/adminRequest'

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 知识库管理路由与管理员身份校验
 */
export const sections = [
  {
    path: 'documents',
    title: '文档管理',
    description: '在这里管理 Markdown 原文、适用岗位和发布版本。',
  },
  {
    path: 'chunks',
    title: '知识切片',
    description: '在这里查看切分后的面试题、所属分类和来源文档。',
  },
  { path: 'tasks', title: '导入任务', description: '在这里跟踪文档导入进度和失败原因。' },
  {
    path: 'search',
    title: '检索测试',
    description: '在这里按岗位测试面试问题，核对召回的知识切片。',
  },
]

export const adminHome = '/admin/knowledge/documents'
export const adminLogin = '/admin/login'

const pages = {
  chunks: () => import('@/views/Admin/Chunks.vue'),
  documents: () => import('@/views/Admin/Documents.vue'),
  search: () => import('@/views/Admin/Search.vue'),
  tasks: () => import('@/views/Admin/ImportTasks.vue'),
}

export const adminRoutes = [
  {
    path: adminLogin,
    meta: { admin: true },
    component: () => import('@/views/Admin/Login.vue'),
  },
  {
    path: '/admin',
    meta: { admin: true },
    redirect: adminHome,
    component: () => import('@/views/Admin/Layout.vue'),
    children: sections.map((section) => ({
      path: 'knowledge/' + section.path,
      meta: section,
      component: pages[section.path] || (() => import('@/views/Admin/Section.vue')),
    })),
  },
  { path: '/admin/:pathMatch(.*)*', redirect: adminHome },
]

export async function guardAdmin(to) {
  const admin = useAdminStore()
  const login = to.path === adminLogin
  if (!admin.token) return login || adminLogin
  try {
    const info = await adminRequest.get('/info')
    admin.restore(info)
    return login ? adminHome : true
  } catch (error) {
    ElMessage.error(error.message)
    return login || adminLogin
  }
}
