import axios from 'axios'
import { useAdminStore } from '@/stores/modules/admin'

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 知识库管理端独立请求实例
 */
const adminRequest = axios.create({
  baseURL: import.meta.env.VITE_ADMIN_API_BASE_URL || 'http://127.0.0.1:8080/goffer/admin',
  timeout: 10000,
})

adminRequest.interceptors.request.use((config) => {
  const admin = useAdminStore()
  if (config.url !== '/login' && admin.token) {
    config.headers.Authorization = `Bearer ${admin.token}`
  }
  return config
})

adminRequest.interceptors.response.use(
  ({ data }) => {
    if (data.code !== '0000000') throw new Error(data.message || '管理请求失败')
    return data.data
  },
  (error) => {
    const admin = useAdminStore()
    const { response, config } = error
    // 旧请求晚到时不能清除新登录的会话。
    if (response?.status === 401 && config.headers.Authorization === `Bearer ${admin.token}`) {
      admin.clear()
    }
    const message =
      (response?.status < 500 || response?.data?.code === '0000200') && response.data?.message
    return Promise.reject(new Error(message || '无法连接管理服务，请稍后重试'))
  },
)

export default adminRequest
