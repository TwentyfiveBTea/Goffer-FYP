import { adminRoutes, guardAdmin } from './admin'
import { createRouter, createWebHistory } from 'vue-router'
import Home from '@/views/Home/index.vue'
import Login from '@/views/Login/index.vue'
import InterviewReview from '@/views/InterviewReview/index.vue'
import MockInterview from '@/views/MockInterview/index.vue'
import HomeAIMock from '@/views/Home/components/HomeAIMock.vue'
import LLMMock from '@/views/MockInterview/components/LLMMock.vue'
import AIgoMock from '@/views/MockInterview/components/AIgoMock.vue'
import HistoryRecord from '@/views/HistoryRecord/index.vue'
import VoiceChat from '@/components/VoiceChat.vue'
import { useUserStore } from '@/stores/modules/user'

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    ...adminRoutes,
    {
      path: '/',
      component: Home,
      children: [
        {
          path: '',
          name: 'homeAiMockLanding',
          component: HomeAIMock,
        },

        {
          path: 'home-mock-chat',
          name: 'homeAiMockChat',
          component: HomeAIMock,
        },
        {
          path: '/hardware-monitor',
          component: () => import('@/views/HardwareMonitor/index.vue'),
        },
        {
          path: '/interview-review',
          component: InterviewReview,
        },
        {
          path: '/mock-interview',
          component: MockInterview,
        },
        {
          path: '/llm-mock',
          component: LLMMock ,
        },
        {
          path: '/aigo-mock',
          component: AIgoMock,
        },
        {
          path: '/history-record/:id',
          name: 'historyDialog',
          component: HistoryRecord,
          props: true,
        },
      ],
    },
    {
      path: '/interview-report/:id',
      component: () => import('@/views/InterviewReview/InterviewReport.vue'),
      props: true,
    },
    {
      path: '/login',
      component: Login,
    },
    {
      path: '/voice-chat',
      component: VoiceChat,
    },
  ],
  // 路由滚动行为定制
  scrollBehavior() {
    // 始终滚动到顶部
    return {
      top: 0,
    }
  },
})

// 本地测试页不纳入 Git，缺少该文件时跳过注册。
if (import.meta.env.DEV) {
  const [loadTestPage] = Object.values(import.meta.glob('../views/test/index.vue'))
  if (loadTestPage) router.addRoute({ path: '/test', component: loadTestPage })
}

router.beforeEach((to) => {
  if (to.meta.admin) return guardAdmin(to)
  const userStore = useUserStore()
  if (to.path !== '/login' && !userStore.token) {
    return '/login'
  }
})

export default router
