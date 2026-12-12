<script setup>
import User from '@/components/User.vue'
import { Operation } from '@element-plus/icons-vue'
// import { useChatStore } from '@/stores/modules/chat'
import * as echarts from 'echarts'
import { ref, onMounted, onUnmounted, nextTick } from 'vue'
import { getScoreTotal, getScoreCategory, getAbilityGrowthCurve } from '@/apis/score'
import { getInterviewHistory, getInterviewMessage, InterviewMode } from '@/apis/chat'
import { formatTime } from '@/utils/format'
import { normalizeSessionIdParam } from '@/utils/sessionId'
import { expandInterviewMessagesForReview } from '@/utils/interviewReviewDisplay'
import { formatAiMessageText } from '@/utils/formatAiDisplay'

const avgScroe = ref(0)
// const chatStore = useChatStore()
const scoreCategoryList = ref([])
const AbilityGrowthCurveList = ref([])
const interviewHistoryData = ref([])
// 获取用户总分
async function getUserScoreTotal() {
  try {
    const res = await getScoreTotal()
    console.log('获取用户总分', res)
    const body = res?.data
    const total = body?.data
    const n = Number(total)
    if (!Number.isNaN(n)) {
      const floored = Math.floor(n)
      avgScroe.value = Math.min(100, Math.max(0, floored))
    }
  } catch (e) {
    console.error('获取用户总分失败', e)
  }
}

//获取用户分类得分
async function getUserScoreCategory() {
  try {
    const res = await getScoreCategory()
    console.log('获取用户分类得分', res)
    scoreCategoryList.value = Array.isArray(res?.data?.data) ? res.data.data : []
    // console.log('用户分类得分列表', scoreCategoryList.value)
  } catch (e) {
    console.error('获取用户分类得分失败', e)
  }
}

// 获取用户能力成长曲线参数（最后八次）
async function getUserAbilityGrowthCurve() {
  try {
    const res = await getAbilityGrowthCurve()
    console.log('获取用户能力成长曲线参数', res)
    AbilityGrowthCurveList.value = Array.isArray(res?.data?.data) ? res.data.data : []
    // console.log('用户能力成长曲线参数列表', AbilityGrowthCurveList.value)
  } catch (e) {
    console.error('获取用户能力成长曲线参数失败', e)
  }
}

/** 面试历史列表行上附带的赛道，供拉取详情时传 mode */
const INTERVIEW_ROW_TRACK = {
  FRONTEND: 'frontend',
  BACKEND: 'backend',
}

/**
 * 合并后端/前端赛道列表：先写入前端列表（同 sessionId 优先保留前端行的标题与元数据），再补仅出现在后端的记录。
 */
function mergeInterviewHistoryRows(backendList, frontendList) {
  const map = new Map()
  const take = (arr, track) => {
    if (!Array.isArray(arr)) return
    for (const row of arr) {
      const sid = normalizeSessionIdParam(row?.sessionId ?? row?.id)
      if (!sid || sid === '0') continue
      if (map.has(sid)) continue
      const modeNum =
        row?.mode ??
        row?.interviewMode ??
        (track === INTERVIEW_ROW_TRACK.FRONTEND ? InterviewMode.FRONTEND : InterviewMode.BACKEND)
      map.set(sid, {
        ...row,
        _interviewTrack: track,
        _interviewModeForApi:
          Number(modeNum) === InterviewMode.FRONTEND
            ? InterviewMode.FRONTEND
            : InterviewMode.BACKEND,
      })
    }
  }
  take(frontendList, INTERVIEW_ROW_TRACK.FRONTEND)
  take(backendList, INTERVIEW_ROW_TRACK.BACKEND)
  return [...map.values()].sort((a, b) => {
    const ta = new Date(a?.createTime ?? a?.crateTime ?? 0).getTime()
    const tb = new Date(b?.createTime ?? b?.crateTime ?? 0).getTime()
    return tb - ta
  })
}

// 获取面试历史信息（后端 + 前端模拟面试均展示）
async function getInterviewHistoryMessages() {
  try {
    const [resBack, resFront] = await Promise.all([
      getInterviewHistory(undefined, { mode: InterviewMode.BACKEND }),
      getInterviewHistory(undefined, { mode: InterviewMode.FRONTEND }),
    ])
    const listBack = resBack?.data?.data
    const listFront = resFront?.data?.data
    interviewHistoryData.value = mergeInterviewHistoryRows(
      Array.isArray(listBack) ? listBack : [],
      Array.isArray(listFront) ? listFront : [],
    )
    console.log('获取面试历史', interviewHistoryData.value)
  } catch (e) {
    console.error('获取面试历史失败，回退为单次请求', e)
    try {
      const interviewHistory = await getInterviewHistory()
      const raw = interviewHistory?.data?.data
      interviewHistoryData.value = Array.isArray(raw) ? raw : []
    } catch (e2) {
      console.error(e2)
      interviewHistoryData.value = []
    }
  }
}

// 获取面试对话消息（按需获取）
function normalizeInterviewMessagesFromApi(body) {
  let list = []
  if (body == null) return []
  if (Array.isArray(body)) list = body
  else if (Array.isArray(body.messages)) list = body.messages
  else if (Array.isArray(body.records)) list = body.records
  else if (Array.isArray(body.list)) list = body.list
  return list.map((m) => {
    const r = String(m?.role ?? m?.sender ?? m?.speaker ?? '').toLowerCase()
    let role = 'user'
    if (['ai', 'assistant', 'system', 'interviewer', 'bot'].includes(r)) role = 'ai'
    const text = m?.text ?? m?.content ?? m?.message ?? ''
    return { role, text: String(text) }
  })
}
/** 展开行时按 sessionId 拉取对话；同一 session 只请求一次（缓存） */
const expandInterviewMessages = ref({})
const expandInterviewLoading = ref({})

/** 面试回顾展开区：AI 长文拆成「过程」与「总结评价」两条气泡 */
function reviewDisplayMessages(sessionId) {
  const key = String(sessionId ?? '')
  const raw = expandInterviewMessages.value[key]
  return expandInterviewMessagesForReview(raw)
}

async function onInterviewExpandChange(row, expandedRows) {
  const sid = normalizeSessionIdParam(row?.sessionId ?? row?.id)
  // console.log('当前面试记录sessionId', sid)
  if (!sid) return
  const key = sid
  const opened = expandedRows.some((r) => normalizeSessionIdParam(r?.sessionId ?? r?.id) === key)
  if (!opened) return
  if (expandInterviewMessages.value[key] !== undefined) return
  expandInterviewLoading.value = { ...expandInterviewLoading.value, [key]: true }
  try {
    const mode =
      row?._interviewModeForApi ??
      (row?._interviewTrack === INTERVIEW_ROW_TRACK.FRONTEND
        ? InterviewMode.FRONTEND
        : InterviewMode.BACKEND)
    let res = await getInterviewMessage(sid, undefined, { mode })
    let body = res?.data?.data
    let msgs = normalizeInterviewMessagesFromApi(body)
    if (!msgs.length && mode === InterviewMode.FRONTEND) {
      res = await getInterviewMessage(sid, undefined, { mode: InterviewMode.BACKEND })
      body = res?.data?.data
      msgs = normalizeInterviewMessagesFromApi(body)
    } else if (!msgs.length && mode === InterviewMode.BACKEND) {
      res = await getInterviewMessage(sid, undefined, { mode: InterviewMode.FRONTEND })
      body = res?.data?.data
      msgs = normalizeInterviewMessagesFromApi(body)
    }
    expandInterviewMessages.value = { ...expandInterviewMessages.value, [key]: msgs }
  } catch (e) {
    console.error('获取面试消息失败', e)
    expandInterviewMessages.value = { ...expandInterviewMessages.value, [key]: [] }
  } finally {
    expandInterviewLoading.value = { ...expandInterviewLoading.value, [key]: false }
  }
}

const growthChartRef = ref(null)
let growthChart = null

/** 取时间字段：接口可能为 crateTime 拼写 */
function rowTime(row) {
  return row?.crateTime ?? row?.createTime ?? ''
}

/** 将时间格式化为横轴短标签 */
function formatAxisLabel(t) {
  if (t == null || t === '') return ''
  const d = new Date(t)
  if (!Number.isNaN(d.getTime())) {
    return `${d.getMonth() + 1}-${String(d.getDate()).padStart(2, '0')}`
  }
  return String(t).slice(0, 10)
}

const GROWTH_LINE_COLORS = [
  '#ec5b13',
  '#1f2937',
  '#3b82f6',
  '#9ca3af',
  '#10b981',
  '#8b5cf6',
  '#f59e0b',
]

/** 横轴固定 8 个槽位（与「最近 8 场」一致）；不足时在右侧补空类目，避免仅 1 个点时缩在图中间 */
const GROWTH_X_SLOT_COUNT = 8

/**
 * 【新增】根据接口列表生成 ECharts option：按 category 分组，横轴为去重后的时间轴（最多取最近 8 个时间点）
 * 每条折线在各时间点无数据则用 null，connectNulls 连接
 */
function buildGrowthOptionFromApi(list) {
  const rows = Array.isArray(list) ? list : []
  if (rows.length === 0) return null

  const normalized = rows
    .map((r) => ({
      category: String(r?.category ?? '未分类'),
      score: Math.min(100, Math.max(0, Number(r?.score) || 0)),
      t: rowTime(r),
    }))
    .filter((r) => r.t)

  if (normalized.length === 0) return null

  const timeSet = [...new Set(normalized.map((r) => r.t))].sort(
    (a, b) => new Date(a).getTime() - new Date(b).getTime(),
  )
  const axisTimes = timeSet.length > 8 ? timeSet.slice(-8) : timeSet
  const labels = axisTimes.map(formatAxisLabel)
  /** 右侧补位，使真实时间点从横轴左侧依次排列，不单独居中 */
  const xAxisData = [...labels]
  while (xAxisData.length < GROWTH_X_SLOT_COUNT) {
    xAxisData.push('')
  }

  const byCategory = new Map()
  for (const r of normalized) {
    if (!byCategory.has(r.category)) byCategory.set(r.category, new Map())
    byCategory.get(r.category).set(r.t, r.score)
  }

  const legendData = [...byCategory.keys()]
  const series = legendData.map((name, idx) => {
    const tMap = byCategory.get(name)
    const data = axisTimes.map((t) => {
      const v = tMap.get(t)
      return v !== undefined ? v : null
    })
    while (data.length < GROWTH_X_SLOT_COUNT) {
      data.push(null)
    }
    const color = GROWTH_LINE_COLORS[idx % GROWTH_LINE_COLORS.length]
    const thick = idx === 0
    return {
      name,
      type: 'line',
      smooth: true,
      connectNulls: true,
      data,
      symbol: 'circle',
      symbolSize: thick ? 8 : 5,
      lineStyle: { width: thick ? 3 : 2, color },
      itemStyle: { color },
    }
  })

  return {
    color: GROWTH_LINE_COLORS,
    tooltip: { trigger: 'axis' },
    legend: {
      right: 16,
      top: 0,
      data: legendData,
      itemWidth: 10,
      itemHeight: 10,
      textStyle: { fontSize: 12, color: '#4b5563' },
    },
    grid: { left: 44, right: 20, top: 44, bottom: 28 },
    xAxis: {
      type: 'category',
      boundaryGap: false,
      data: xAxisData,
      axisLine: { lineStyle: { color: '#e5e7eb' } },
      axisTick: { alignWithLabel: true },
      axisLabel: {
        color: '#6b7280',
        fontSize: 11,
        formatter: (val) => (val != null && String(val).trim() !== '' ? val : ''),
      },
    },
    yAxis: {
      type: 'value',
      min: 0,
      max: 100,
      interval: 25,
      splitLine: { lineStyle: { type: 'dashed', color: '#f3f4f6' } },
      axisLabel: { color: '#6b7280', fontSize: 11 },
    },
    series,
  }
}

/** 【修改】初始化图表：优先用接口数据；无数据时回退到原先的 buildGrowthOption（见上方注释块内的静态实现，此处内联一份供回退） */
function initGrowthChart() {
  if (!growthChartRef.value) return
  if (!growthChart) {
    growthChart = echarts.init(growthChartRef.value)
  }
  const fromApi = buildGrowthOptionFromApi(AbilityGrowthCurveList.value)
  if (fromApi) {
    growthChart.setOption(fromApi, true)
    return
  }
  // 无接口数据时的回退：与注释块中 buildGrowthOption 一致（避免空画布）
  const growthDates = ['10-25', '10-30', '11-05', '11-10', '11-12', '11-15', '11-18', '11-20']
  const growthTotal = [48, 52, 58, 62, 68, 72, 80, 85]
  const growthJavaCollection = [42, 45, 50, 55, 58, 62, 68, 72]
  const growthJavaConcurrent = [40, 44, 48, 52, 58, 62, 70, 75]
  const growthMysql = [45, 48, 52, 56, 60, 65, 72, 78]
  growthChart.setOption(
    {
      color: ['#ec5b13', '#1f2937', '#3b82f6', '#9ca3af'],
      tooltip: { trigger: 'axis' },
      legend: {
        right: 16,
        top: 0,
        data: ['总分', 'Java 集合', 'Java 并发', 'MySQL'],
        itemWidth: 10,
        itemHeight: 10,
        textStyle: { fontSize: 12, color: '#4b5563' },
      },
      grid: { left: 44, right: 20, top: 44, bottom: 28 },
      xAxis: {
        type: 'category',
        boundaryGap: false,
        data: growthDates,
        axisLine: { lineStyle: { color: '#e5e7eb' } },
        axisLabel: { color: '#6b7280', fontSize: 11 },
      },
      yAxis: {
        type: 'value',
        min: 0,
        max: 100,
        interval: 25,
        splitLine: { lineStyle: { type: 'dashed', color: '#f3f4f6' } },
        axisLabel: { color: '#6b7280', fontSize: 11 },
      },
      series: [
        {
          name: '总分',
          type: 'line',
          smooth: true,
          data: growthTotal,
          symbol: 'circle',
          symbolSize: 8,
          lineStyle: { width: 3, color: '#ec5b13' },
          itemStyle: { color: '#ec5b13' },
        },
        {
          name: 'Java 集合',
          type: 'line',
          smooth: true,
          data: growthJavaCollection,
          symbol: 'circle',
          symbolSize: 5,
          lineStyle: { width: 2, color: '#1f2937' },
          itemStyle: { color: '#1f2937' },
        },
        {
          name: 'Java 并发',
          type: 'line',
          smooth: true,
          data: growthJavaConcurrent,
          symbol: 'circle',
          symbolSize: 5,
          lineStyle: { width: 2, color: '#3b82f6' },
          itemStyle: { color: '#3b82f6' },
        },
        {
          name: 'MySQL',
          type: 'line',
          smooth: true,
          data: growthMysql,
          symbol: 'circle',
          symbolSize: 5,
          lineStyle: { width: 2, color: '#9ca3af' },
          itemStyle: { color: '#9ca3af' },
        },
      ],
    },
    true,
  )
}

function onGrowthResize() {
  growthChart?.resize()
}

// onMounted(() => {
//   nextTick(() => {
//     initGrowthChart()
//     window.addEventListener('resize', onGrowthResize)
//   })
//   getUserAbilityGrowthCurve()
//   getUserScoreCategory()
//   getUserScoreTotal()
// })
onMounted(async () => {
  getInterviewHistoryMessages()
  await Promise.all([getUserAbilityGrowthCurve(), getUserScoreCategory(), getUserScoreTotal()])
  await nextTick()
  initGrowthChart()
  window.addEventListener('resize', onGrowthResize)
})

onUnmounted(() => {
  window.removeEventListener('resize', onGrowthResize)
  growthChart?.dispose()
  growthChart = null
})
</script>

<template>
  <div class="content-wrapper">
    <div class="header" ref="header">
      <h3>面试表现回顾</h3>
      <User class="userComponent" />
    </div>
    <div class="clear"></div>

    <div class="inter-performance">
      <!-- 左侧：平均面试得分 -->
      <div class="score-card">
        <div class="card-title">平均面试得分</div>
        <div class="cricle-wrap">
          <el-progress
            type="circle"
            :percentage="avgScroe"
            :stroke-width="12"
            :width="160"
            :show-text="false"
            color="#ec5b13"
          />
          <div class="circle-text">{{ avgScroe }}分</div>
        </div>
      </div>
      <!-- 右侧：技术栈得分细分 -->
      <div class="detail-card">
        <div class="detail-header">
          <div class="detail-score">技术栈得分细分</div>
        </div>

        <div class="list-detail">
          <div class="tech-list" v-for="item in scoreCategoryList" :key="item.category">
            <div class="tech-item">
              <div class="tech-name">{{ item.category }}</div>
              <span class="tech-percent">{{ item.score }}%</span>
              <el-progress
                :percentage="item.score"
                :stroke-width="10"
                :show-text="false"
                class="tech-progress"
                color="#000"
              />
            </div>
          </div>
        </div>
      </div>
    </div>

    <!--  能力成长曲线 -->
    <div class="growth-section">
      <div class="growth-card">
        <div class="growth-card-head">
          <div class="growth-title-wrap">
            <span class="growth-title-bar" aria-hidden="true"></span>
            <h4 class="growth-title">能力成长曲线</h4>
          </div>
        </div>
        <div ref="growthChartRef" class="growth-chart" />
        <p class="growth-footer">基于最近 8 场面试表现的成长趋势</p>
      </div>
    </div>

    <!-- 模拟面试历史 -->
    <div class="inter-history">
      <div class="history-card">
        <div class="history-header">
          <div class="history-title"><h4>模拟面试历史</h4></div>
          <el-icon class="history-icon" :size="20"><Operation /></el-icon>
        </div>
        <el-table
          class="history-table"
          :data="interviewHistoryData"
          row-key="sessionId"
          @expand-change="onInterviewExpandChange"
        >
          <el-table-column prop="sessionId" label="面试ID" width="150"></el-table-column>
          <el-table-column prop="title" label="面试标题" width="150"></el-table-column>
          <el-table-column label="面试日期" width="200">
            <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
          </el-table-column>
          <el-table-column label="各部分得分" min-width="260">
            <template #default="{ row }">
              <div class="part-scores">
                <div
                  class="history-score"
                  v-for="s in row.categoryScoreRespDTOList"
                  :key="s.category"
                >
                  {{ s.category }}:{{ s.score }}
                </div>
              </div>
            </template>
          </el-table-column>
          <el-table-column type="expand" label="查看详情" width="110" align="center">
            <template #default="{ row }">
              <div class="history-chat-area">
                <div v-if="expandInterviewLoading[String(row.sessionId)]" class="chat-empty">
                  加载中…
                </div>
                <div
                  class="chat-area"
                  v-else-if="expandInterviewMessages[String(row.sessionId)]?.length"
                >
                  <div
                    class="chat-row"
                    v-for="(msg, idx) in reviewDisplayMessages(row.sessionId)"
                    :key="'m-' + row.sessionId + '-' + idx"
                    :class="msg.role"
                  >
                    <div class="chat-left" v-if="msg.role === 'ai'">
                      <div class="chat-ai-icon"><img src="/src/assets/ai-talking-logo.png" /></div>
                      <div class="chat-sender">AI面试官</div>
                      <div class="chat-text">{{ formatAiMessageText(msg.text) }}</div>
                    </div>
                    <div class="chat-right" v-if="msg.role === 'user'">
                      <div class="chat-right-head">
                        <div class="chat-sender">候选人-{{ row.candidateName || '用户' }}</div>
                        <div class="chat-ai-icon"><img src="/src/assets/user.png" alt="" /></div>
                      </div>
                      <div class="chat-text">{{ formatAiMessageText(msg.text) }}</div>
                    </div>
                  </div>
                </div>
                <div class="chat-empty" v-else>暂无对话记录</div>
              </div>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </div>
  </div>
</template>

<style lang="less" scoped>
.content-wrapper {
  margin-top: -10px;
  .header {
    position: fixed;
    width: 850px;
    height: 50px;
    background-color: #fff;
    z-index: 10;
  }
  h3 {
    padding-left: 40px;
    margin: 0;
    line-height: 50px;
    font-size: 18px;
    font-weight: 600;
    color: #1f2937;
  }
  .userComponent {
    position: absolute;
    right: 40px;
    top: 0;
  }

  .clear {
    width: 100%;
    height: 50px;
  }

  .inter-performance {
    display: flex;
    margin-top: 40px;
    gap: 24px;
    width: 100%;
    min-height: 320px;
    // padding: 0 8px;
  }
  .score-card {
    position: relative;
    width: 250px;
    height: 320px;
    background-color: #fff;
    border: 1px solid gray;
    border-radius: 15px;
  }
  .card-title {
    display: flex;
    justify-content: center;
    margin-top: 60px;
    font-size: 14px;
    color: gray;
  }
  .cricle-wrap {
    margin-top: 10px;
    display: flex;
    justify-content: center;
    align-items: center;
  }
  .circle-text {
    position: absolute;
    font-size: 30px;
    font-weight: bold;
    align-items: center;
  }

  .detail-card {
    width: 600px;
    height: 320px;
    background-color: #fff;
    border: 1px solid gray;
    border-radius: 15px;
  }
  .detail-header {
    margin-left: 30px;
    width: 500px;
    height: 50px;
    display: flex;
    flex-direction: row;
    justify-content: space-between;
    align-items: center;
  }
  .detail-score {
    font-size: 18px;
    font-weight: 700;
  }
  .list-detail {
    width: 550px;
    height: 270px;
    box-sizing: border-box;
    padding-right: 4px;
    overflow-x: hidden;
    overflow-y: auto;
    scrollbar-width: thin;
    scrollbar-color: rgba(0, 0, 0, 0.28) transparent;

    &::-webkit-scrollbar {
      width: 4px;
    }
    &::-webkit-scrollbar-track {
      background: transparent;
    }
    &::-webkit-scrollbar-thumb {
      background: rgba(0, 0, 0, 0.28);
      border-radius: 2px;
    }
  }
  .tech-list {
    margin-left: 20px;
    margin-right: 20px;
    width: auto;
    max-width: 100%;
    height: 50px;
    display: flex;
    flex-direction: column;
  }
  .tech-item {
    position: relative;
    width: 100%;
    height: 50px;

    .tech-name {
      position: absolute;
      left: 0px;
      top: 0px;
    }
    .tech-percent {
      position: absolute;
      right: 20px;
      top: 0px;
    }
    .tech-progress {
      margin-top: 30px;
    }
  }

  .growth-section {
    width: 100%;
    margin-top: 24px;
  }
  .growth-card {
    box-sizing: border-box;
    width: 100%;
    padding: 16px 20px 12px;
    background-color: #fff;
    border: 1px solid #e5e7eb;
    border-radius: 15px;
    box-shadow: 0 1px 3px rgba(0, 0, 0, 0.08);
  }
  .growth-card-head {
    margin-bottom: 4px;
  }
  .growth-title-wrap {
    display: flex;
    align-items: center;
    gap: 10px;
  }
  .growth-title-bar {
    width: 4px;
    height: 18px;
    border-radius: 2px;
    background: #ec5b13;
    flex-shrink: 0;
  }
  .growth-title {
    margin: 0;
    font-size: 16px;
    font-weight: 600;
    color: #1f2937;
  }
  .growth-chart {
    width: 100%;
    height: 300px;
  }
  .growth-footer {
    margin: 4px 0 0;
    text-align: center;
    font-size: 13px;
    color: #9ca3af;
  }

  .inter-history {
    width: 100%;
    min-height: 400px;
    margin-top: 24px;
    // padding: 0 8px;
  }
  .history-card {
    width: 100%;
    box-sizing: border-box;
    border-radius: 15px;
    box-shadow: 0 1px 3px rgba(0, 0, 0, 0.08);
    border: 1px solid #e5e7eb;
    overflow: hidden;
  }
  .history-header {
    display: flex;
    justify-content: space-between;
    width: 100%;
    height: 70px;
    background-color: #fff;
  }
  .history-title {
    padding-left: 20px;
  }
  .history-icon {
    margin: 20px;
  }
  .history-table {
    --el-table-border-color: #e5e7eb;
    --el-table-header-bg-color: #f9fafb;
  }
  .part-scores {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: flex-start;
    gap: 8px;
    min-height: 0;
    box-sizing: border-box;
  }
  .history-score {
    display: inline-flex;
    align-items: center;
    justify-content: flex-start;
    margin: 0;
    border-radius: 6px;
    background-color: rgb(241, 245, 249);
    font-size: 12px;
    line-height: 1.2;
    padding: 4px 10px;
    color: #111827;
    white-space: nowrap;
    box-sizing: border-box;
  }
  :deep(.history-table .el-table__body .el-table__cell) {
    vertical-align: middle;
  }
  :deep(.history-table .el-table__body .el-table__cell .cell) {
    line-height: 1.35;
    padding-top: 6px;
    padding-bottom: 6px;
  }
  .history-chat-area {
    display: flex;
    flex-direction: column;
    width: 100%;
  }
  .chat-area {
    width: 90%;
    margin: 0 auto;
    display: flex;
    flex-direction: column;
  }
  .chat-row {
    width: 100%;
  }
  .chat-left {
    display: flex;
    flex-direction: column;
    justify-content: flex-start;
    .chat-ai-icon img {
      margin-top: 20px;
      margin-left: 20px;
      width: 30px;
      height: 30px;
    }
    .chat-sender {
      margin-top: -30px;
      margin-left: 70px;
    }
    .chat-text {
      margin-top: 10px;
      margin-left: 20px;
      width: fit-content;
      max-width: min(500px, 92%);
      min-width: 0;
      box-sizing: border-box;
      word-break: break-word;
      border-top-right-radius: 15px;
      border-bottom-right-radius: 15px;
      border-bottom-left-radius: 15px;
      background-color: rgb(241, 245, 249);
      padding: 6px 12px;
      line-height: 1.5;
      font-size: 12px;
    }
  }
  .chat-right {
    display: flex;
    flex-direction: column;
    align-items: flex-end;
    width: 100%;
    box-sizing: border-box;
    padding-right: 20px;
    .chat-right-head {
      display: flex;
      flex-direction: row;
      align-items: center;
      justify-content: flex-end;
      gap: 8px;
    }
    .chat-ai-icon img {
      width: 30px;
      height: 30px;
      display: block;
    }
    .chat-sender {
      margin: 0;
      flex-shrink: 0;
      font-size: 12px;
      color: #6b7280;
    }
    .chat-text {
      margin-top: 8px;
      width: fit-content;
      max-width: min(500px, 100%);
      min-width: 0;
      box-sizing: border-box;
      word-break: break-word;
      border-top-left-radius: 15px;
      border-bottom-right-radius: 15px;
      border-bottom-left-radius: 15px;
      background: rgb(236, 91, 19);
      color: #fff;
      padding: 6px 12px;
      line-height: 1.5;
      font-size: 12px;
    }
  }
  .chat-empty {
    display: flex;
    justify-content: center;
    align-items: center;
    height: 150px;
    font-size: 15px;
    color: gray;
  }
  //历史
  // .history-card {
  //   background: #fff;
  //   border-radius: 12px;
  //   box-shadow: 0 1px 3px rgba(0, 0, 0, 0.08);
  //   border: 1px solid #e5e7eb;
  //   overflow: hidden;
  // }

  // .history-header {
  //   display: flex;
  //   align-items: center;
  //   justify-content: space-between;
  //   padding: 16px 20px;
  //   border-bottom: 1px solid #e5e7eb;
  // }
  // .history-title {
  //   margin: 0;
  //   font-size: 16px;
  //   font-weight: 600;
  //   color: #1f2937;
  // }
  // .filter-icon {
  //   color: #6b7280;
  //   cursor: pointer;
  // }

  // .history-table {
  //   --el-table-border-color: #e5e7eb;
  //   --el-table-header-bg-color: #f9fafb;
  // }
  // .history-table :deep(.el-table__header th) {
  //   font-weight: 600;
  //   color: #374151;
  //   font-size: 14px;
  // }
  // .history-table :deep(.el-table__row:hover > td) {
  //   background-color: #f9fafb;
  // }
  // .score-tag {
  //   margin-right: 8px;
  //   margin-bottom: 4px;
  //   background-color: #e5e7eb;
  //   color: #374151;
  //   border: none;
  // }
  // .score-tag.small {
  //   margin-right: 6px;
  // }

  // .expand-detail {
  //   padding: 16px 20px;
  //   background: #fafafa;
  // }
  // .detail-overview {
  //   display: flex;
  //   flex-wrap: wrap;
  //   align-items: center;
  //   gap: 16px 24px;
  //   padding: 12px 16px;
  //   background: #fff;
  //   border-radius: 8px;
  //   margin-bottom: 16px;
  //   border: 1px solid #e5e7eb;
  // }
  // .overview-item {
  //   font-size: 14px;
  //   color: #4b5563;
  // }
  // .overview-scores {
  //   display: inline-flex;
  //   align-items: center;
  //   gap: 8px;
  // }
  // .view-detail-text {
  //   margin-left: auto;
  //   color: #f59e42;
  //   cursor: pointer;
  // }

  // .chat-area {
  //   display: flex;
  //   flex-direction: column;
  //   gap: 16px;
  // }
  // .chat-row {
  //   display: flex;
  //   width: 100%;
  // }
  // .chat-row .bubble-wrap {
  //   display: flex;
  //   align-items: flex-start;
  //   max-width: 85%;
  // }
  // .chat-row .bubble-wrap.left {
  //   justify-content: flex-start;
  // }
  // .chat-row .bubble-wrap.right {
  //   margin-left: auto;
  //   justify-content: flex-end;
  // }
  // .avatar {
  //   flex-shrink: 0;
  //   width: 36px;
  //   height: 36px;
  //   border-radius: 4px;
  //   display: flex;
  //   align-items: center;
  //   justify-content: center;
  //   font-size: 18px;
  // }
  // .ai-avatar {
  //   background: #1f2937;
  //   color: #fff;
  //   margin-right: 10px;
  // }
  // .ai-icon {
  //   font-weight: 700;
  //   font-style: italic;
  // }
  // .user-avatar {
  //   background: #fef3c7;
  //   margin-left: 10px;
  // }
  // .bubble {
  //   padding: 10px 14px;
  //   border-radius: 12px;
  //   font-size: 14px;
  //   line-height: 1.5;
  // }
  // .ai-bubble {
  //   background: #e5e7eb;
  //   color: #1f2937;
  // }
  // .user-bubble {
  //   background: #f59e42;
  //   color: #fff;
  // }
  // .sender {
  //   font-size: 12px;
  //   color: #6b7280;
  //   margin-bottom: 4px;
  // }
  // .user-bubble .sender {
  //   color: rgba(255, 255, 255, 0.9);
  // }
  // .chat-empty {
  //   text-align: center;
  //   color: #9ca3af;
  //   padding: 24px;
  //   font-size: 14px;
  // }

  // .history-table :deep(.el-table__expand-icon--expanded) {
  //   color: #f59e42;
  // }
}
</style>
