import { ElMessage } from 'element-plus'
import router from '@/router'
import axios from 'axios'
import JSONbigint from 'json-bigint'
import { useUserStore } from '@/stores'
// 用户端 HTTP、面试 SSE 和独立监测共用同一服务地址。
const baseURL = import.meta.env.VITE_USER_API_BASE_URL || 'http://127.0.0.1:8000'

/** 与 SSE 一致：HTTP JSON 里 int64 sessionId 用默认 JSON.parse 会失真；超长整型按原始十进制字符串保留 */
const httpJsonParser = JSONbigint({ storeAsString: true })

function transformJsonResponse(data) {
  if (data == null || data === '') return data
  if (typeof data !== 'string') return data
  const trimmed = data.trim()
  if (!trimmed) return data
  const c0 = trimmed[0]
  if (c0 !== '{' && c0 !== '[') return data
  try {
    return httpJsonParser.parse(trimmed)
  } catch {
    try {
      return JSON.parse(trimmed)
    } catch {
      return data
    }
  }
}

const instance = axios.create({
  baseURL,
  timeout: 10000,
  transformResponse: [transformJsonResponse],
})

//请求拦截器
instance.interceptors.request.use(
  (config) => {
    const userStore = useUserStore()
    if (userStore.token) {
      config.headers.Authorization = `Bearer ${userStore.token}`
    }
    return config
  },
  (err) => Promise.reject(err),
)

//响应拦截器
instance.interceptors.response.use(
  (res) => {
    const data = res.data
    if (data instanceof Blob || data instanceof ArrayBuffer) {
      return res
    }
    if (
      data &&
      typeof data === 'object' &&
      !Array.isArray(data) &&
      Object.prototype.hasOwnProperty.call(data, 'code')
    ) {
      const code = data.code
      const isBizSuccess = code === '0000000' || code === '' || code === null || code === undefined
      if (isBizSuccess) {
        return res
      }
      ElMessage.error(data.message || '服务异常')
      return Promise.reject(data)
    }
    return res
  },
  (err) => {
    if (err.response?.status === 401) {
      router.push('/login')
    }
    ElMessage.error(err.response?.data?.message || err.message || '服务异常')
    return Promise.reject(err)
  },
)

export default instance
export { baseURL }
