<script setup>
/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/23
 * @Description: 本人面试复盘、单次自述授权和可打印报告
 */
import { ref, shallowRef, computed, nextTick, onBeforeUnmount, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import request from '@/utils/request'
import ReportChart from './ReportChart.vue'

const props = defineProps({ id: { type: String, required: true } })
const router = useRouter()
const report = shallowRef()
const draft = ref('')
const consent = ref(false)
const error = ref('')
const busy = ref(false)
watch(draft, () => {
  consent.value = false
})
const path = computed(() => '/goffer/interview/report/' + encodeURIComponent(props.id))
const metrics = computed(() =>
  [
    ['heart', '心率', 'bpm'],
    ['oxygen', '血氧估算', '%'],
  ].filter(([k]) => report.value?.[k]),
)
const states = {
  UNAVAILABLE: '评分尚未生成',
  PENDING: '尚未授权生成',
  RUNNING: '正在生成，完成后可重新导出',
  FAILED: '生成失败或超时，可以重新授权再试',
  INSUFFICIENT: '明确的感受自述不足，暂不分析',
}
const sources = { REAL: '实体设备', REPLAY: '模拟回放 · 非本人实测' }
const duration = (ms) => Math.floor(ms / 60000) + '分' + (Math.floor(ms / 1000) % 60) + '秒'
const fmt = (v) => Number(Number(v).toFixed(1))
let timer,
  revision = 0
async function load(initial = false) {
  const rev = ++revision
  clearTimeout(timer)
  try {
    const { data } = await request.get(path.value)
    if (rev !== revision) return false
    report.value = data.data
    error.value = ''
    if (initial) draft.value = report.value.statements.join('。')
    if (report.value.psychologyStatus === 'RUNNING') timer = setTimeout(() => load(), 2000)
    return true
  } catch (e) {
    if (rev === revision) {
      if ([401, 403, 404].includes(e.response?.status)) report.value = null
      error.value = '报告暂不可用，请确认面试归属或稍后重试。'
    }
    return false
  }
}
watch(
  () => props.id,
  () => {
    report.value = null
    consent.value = false
    draft.value = ''
    load(true)
  },
  { immediate: true },
)
onBeforeUnmount(() => {
  revision++
  clearTimeout(timer)
})
async function generate() {
  if (!consent.value || busy.value) return
  busy.value = true
  try {
    await request.post(path.value + '/reflection', { statement: draft.value, consent: true })
    consent.value = false
    await load()
  } catch {
    error.value = '提交失败，请稍后再试。'
  } finally {
    busy.value = false
  }
}
async function printReport() {
  if (!(await load())) return
  await nextTick()
  await document.fonts.ready
  await new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve)))
  const original = document.title
  document.title =
    'Goffer-' + (report.value.source === 'REPLAY' ? '模拟回放-' : '') + report.value.title
  try {
    window.print()
  } finally {
    document.title = original
  }
}
async function remove(permanent) {
  try {
    await ElMessageBox.confirm(
      permanent
        ? '将永久删除本场对话、评分、自述分析和测量记录，无法恢复。'
        : '将从历史和能力统计中隐藏本场面试，数据仍保留。',
      permanent ? '彻底删除面试' : '移出历史',
      {
        confirmButtonText: permanent ? '确认彻底删除' : '确认移出',
        cancelButtonText: '取消',
        type: 'warning',
      },
    )
    await request.delete(path.value, { params: { permanent } })
    router.replace('/interview-review')
  } catch (e) {
    if (e !== 'cancel' && e !== 'close') error.value = '删除未完成'
  }
}
</script>
<template>
  <main class="report">
    <nav>
      <RouterLink to="/interview-review">← 面试回顾</RouterLink>
      <el-button v-if="report" type="primary" round @click="printReport">导出 PDF</el-button>
    </nav>
    <small class="print-tip">导出时请在打印窗口选择「另存为 PDF」。</small>
    <p v-if="error" role="alert">{{ error }}</p>
    <template v-if="report">
      <header>
        <div class="line">
          <strong>Goffer　/　面试复盘</strong
          ><b v-if="report.source" :class="{ demo: report.source === 'REPLAY' }">{{
            sources[report.source]
          }}</b>
        </div>
        <h1>{{ report.title }}</h1>
        <p>
          {{ new Date(report.start).toLocaleString('zh-CN') }}　·　{{
            duration(report.end - report.start)
          }}　·　{{ report.finished ? '已结束' : '进行中' }}
        </p>
      </header>
      <section>
        <h2>能力表现</h2>
        <div v-if="report.scores" class="split">
          <div>
            <div class="score">{{ report.totalScore }} <small>分</small></div>
            <div class="line category" v-for="(score, name) in report.scores" :key="name">
              <span>{{ name }}</span
              ><b>{{ score }}</b>
            </div>
          </div>
          <ReportChart v-if="Object.keys(report.scores).length >= 3" :report="report" radar />
        </div>
        <p v-else>暂无评分，完成面试后可查看。</p>
        <template
          v-for="(title, key) in {
            evaluation: '总体评价',
            advantages: '优势',
            disadvantages: '待提升',
            suggestion: '改进建议',
          }"
          :key="key"
        >
          <h3 v-if="report[key]">{{ title }}</h3>
          <p v-if="report[key]">{{ report[key] }}</p>
        </template>
      </section>
      <section v-if="report.source" class="monitoring">
        <div class="line">
          <h2>生理趋势</h2>
          <b :class="{ demo: report.source === 'REPLAY' }">{{ sources[report.source] }}</b>
        </div>
        <template v-if="metrics.length">
          <div class="split">
            <div class="metric" v-for="[key, title, unit] in metrics" :key="key">
              {{ title }}均值　<strong>{{ fmt(report[key].average) }} {{ unit }}</strong>
              <p>最低 {{ fmt(report[key].min) }}　最高 {{ fmt(report[key].max) }}</p>
              <p>有效 {{ fmt(report[key].seconds) }} 秒 · 占面试 {{ fmt(report[key].percent) }}%</p>
            </div>
          </div>
          <ReportChart :report="report" />
          <p>
            横轴为面试经过时间，虚线对应提问。断流和无效读数留空。血氧未经校准，测量数据不参与评分或
            AI 分析。
          </p>
        </template>
        <p v-else>已开启监测，本场没有有效读数。</p>
      </section>
      <section v-if="report.questions.length">
        <h2>逐题回顾</h2>
        <article v-for="(q, i) in report.questions" :key="i">
          <strong
            >Q{{ i + 1 }}　{{ duration(q.start - report.start) }} –
            {{ duration(q.end - report.start) }}</strong
          >
          <p>{{ q.text }}</p>
          <template v-if="metrics.length">
            <template v-for="[key, title, unit] in metrics" :key="key">
              <small v-if="q[key]"
                >{{ title }}均值 {{ fmt(q[key].average) }} {{ unit }} · 最低 {{ fmt(q[key].min) }} ·
                最高 {{ fmt(q[key].max) }} · 有效 {{ fmt(q[key].seconds) }} 秒（{{
                  fmt(q[key].percent)
                }}%）</small
              >
            </template>
            <small v-if="!q.heart && !q.oxygen">该时段无有效读数</small>
          </template>
        </article>
      </section>
      <section>
        <h2>AI 心理状态分析</h2>
        <template v-if="report.psychology">
          <h3>本人感受</h3>
          <p>“{{ report.psychology.feeling }}”</p>
          <h3>依据</h3>
          <p>{{ report.psychology.basis }}</p>
          <h3>练习建议</h3>
          <p>{{ report.psychology.suggestion }}</p>
        </template>
        <p v-else role="status">{{ states[report.psychologyStatus] }}</p>
        <p>仅回顾本人明确表达的感受，不作诊断，不影响评分。</p>
        <div
          class="actions"
          v-if="report.finished && !['RUNNING', 'UNAVAILABLE'].includes(report.psychologyStatus)"
        >
          <label for="feelings">确认或补充你的感受</label>
          <small
            >请把每条感受独立成句。只提交含感受词的短句，含数字和生理指标的句子会被过滤。</small
          >
          <textarea
            id="feelings"
            v-model="draft"
            maxlength="1200"
            rows="3"
            placeholder="例如，我刚开始有点紧张，后来逐渐放松。"
          ></textarea>
          <label
            ><input type="checkbox" v-model="consent" />
            同意本次将上方的感受片段发送给对话模型，保存结果并替换上次分析。请勿填写身份信息或测量数据。</label
          >
          <el-button type="primary" round :loading="busy" :disabled="!consent" @click="generate">{{
            draft.trim() ? '生成回顾' : '检查自述'
          }}</el-button>
        </div>
      </section>
      <footer v-if="report.finished">
        <el-button link @click="remove(false)">移出历史</el-button
        ><el-button type="danger" link @click="remove(true)">彻底删除</el-button>
      </footer>
    </template>
  </main>
</template>
<style scoped>
.report {
  width: min(900px, 100%);
  margin: auto;
  padding: 26px 18px 64px;
  line-height: 1.65;
  color: #1c3155;
  overflow-wrap: anywhere;
}
nav,
.line,
footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}
nav a,
strong,
.score {
  color: #2254bb;
}
header,
section {
  background: white;
  border: 1px solid #dee6f2;
  border-radius: 22px;
  padding: clamp(16px, 4vw, 32px);
  margin: 18px 0;
}
header {
  background: linear-gradient(120deg, #edf6ff, #fbfcff);
}
h1 {
  font-size: clamp(22px, 4vw, 32px);
  margin: 14px 0 4px;
}
h2 {
  font-size: 21px;
  margin: 0 0 12px;
}
h3 {
  font-size: 16px;
  margin: 16px 0 2px;
}
p,
small,
.actions {
  color: #475b78;
  margin: 5px 0;
  font-size: 15px;
  white-space: pre-wrap;
}
small {
  display: block;
  font-size: 13px;
}
.split {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 290px), 1fr));
  align-items: center;
  gap: 20px;
}
.score {
  font-size: 44px;
  font-weight: 700;
}
.score small {
  display: inline;
}
.category,
article {
  padding: 10px 0;
  border-bottom: 1px solid #e7ecf4;
}
.metric,
.actions {
  padding: 16px;
  background: #f4f7fc;
  border-radius: 14px;
}
.demo {
  padding: 4px 12px;
  border: 1px solid #d99723;
  border-radius: 8px;
  color: #894800;
  background: #fff3ce;
}
textarea {
  width: 100%;
  box-sizing: border-box;
  border: 1px solid #bbc9df;
  border-radius: 10px;
  padding: 10px;
  font: inherit;
  margin: 10px 0;
  display: block;
}
.actions .el-button {
  display: block;
  margin-top: 14px;
}
footer {
  justify-content: flex-end;
}
@media print {
  :global(#__vue-devtools-container__),
  :global(#vue-inspector-container) {
    display: none !important;
  }
  :global(#app) {
    background: white;
  }
  @page {
    size: A4;
    margin: 14mm;
  }
  nav,
  footer,
  .actions,
  .print-tip,
  [role='alert'] {
    display: none;
  }
  .report {
    padding: 0;
    width: 100%;
    print-color-adjust: exact;
  }
  header,
  section {
    margin: 8px 0;
    border: none;
    padding: 10px 0;
  }
  header,
  .split,
  .monitoring,
  article,
  .plot,
  .metric {
    break-inside: avoid;
  }
  h2,
  h3,
  .line {
    break-after: avoid;
  }
  p,
  small {
    orphans: 3;
    widows: 3;
  }
  .split {
    grid-template-columns: 1fr 1fr;
  }
  .report :deep(.plot > div),
  .report :deep(svg) {
    max-width: 100%;
  }
}
</style>
