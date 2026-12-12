import request from '@/utils/request'
import { normalizeSessionIdParam } from '@/utils/sessionId'

// 获取用户总分
export const getScoreTotal = (token) =>
  request.get('/score/total', { headers: token ? { Authorization: `Bearer ${token}` } : {} })

//获取用户分类得分
export const getScoreCategory = (token) =>
  request.get('/score/category', { headers: token ? { Authorization: `Bearer ${token}` } : {} })

//获取用户能力成长曲线参数（最后八次）
export const getAbilityGrowthCurve = (token) =>
  request.get('/score/get-ability-growth-curve', {
    headers: token ? { Authorization: `Bearer ${token}` } : {},
  })
// 获取面试评分详情（路径需带真实 sessionId）
export const getScoreDetail = (sessionId, token) => {
  // const sid = encodeURIComponent(normalizeSessionIdParam(sessionId))
  return request.get(`/goffer/interview/score/${sessionId}`, {
    headers: token ? { Authorization: `Bearer ${token}` } : {},
  })
}
