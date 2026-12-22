<script setup>
import { onBeforeRouteLeave } from 'vue-router'
import { computed, onMounted, onUnmounted, ref, shallowRef } from 'vue'
import { Download, Refresh, Connection, ArrowDown } from '@element-plus/icons-vue'
import { ElMessageBox } from 'element-plus'
import { listDevices, control, subscribe } from '@/apis/hardware'
import MonitorChart from './MonitorChart.vue'

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: 用户端独立设备监测、当前采集控制及本次结果导出
 */
const devices = ref([])
const selected = ref('')
const device = computed(() => devices.value.find((item) => item.deviceId === selected.value))
const sources = { REAL: '实体设备', REPLAY: '模拟回放' }
const current = ref('')
const frame = shallowRef(null)
const busy = ref(false)
const error = ref('')
const expanded = ref(false)
const trend = shallowRef([])
const stateLabels = {
  WARMING: '积累信号',
  DELAYED: '数据延迟',
  ERROR: '采样异常',
  OFFLINE: '设备离线',
}
const quality = ['信号无效', '信号较差', '信号良好']
const status = computed(() => {
  if (!current.value) return '未连接'
  if (!frame.value) return '等待数据'
  return stateLabels[frame.value.state] || quality[frame.value.signalQuality]
})
const elapsed = computed(() => {
  const seconds = frame.value?.elapsedSeconds ?? 0
  return [Math.floor(seconds / 3600), Math.floor(seconds / 60) % 60, seconds % 60]
    .map((x) => String(x).padStart(2, '0'))
    .join(':')
})
const wave = computed(
  () => frame.value?.samples.map(([r, ir], i) => [i / frame.value.sampleRate, r, ir]) || [],
)
const available = computed(
  () =>
    device.value?.online &&
    !device.value.sessionId &&
    (!device.value.occupied || device.value.collectionId),
)
const deviceState = computed(() => {
  if (!device.value?.online) return '离线'
  if (current.value) return '已连接'
  if (device.value.sessionId) return '面试监测中'
  if (device.value.collectionId) return '其他页面连接中'
  return device.value.occupied ? '占用中' : '在线'
})
// 控制凭证仅存在本页内存中。其他标签页需显式确认接管。
const controlId = crypto.randomUUID()
const rows = []
let abort
let poll
let timer
let lastFrame = 0
let disposed = false
let revision = 0

async function refresh() {
  const id = ++revision
  try {
    const list = await listDevices()
    if (id !== revision || disposed) return
    devices.value = list
    if (!device.value && !busy.value) {
      if (current.value) stop()
      selected.value =
        (list.find((item) => item.collectionId) || list.find((item) => item.online) || list[0])
          ?.deviceId || ''
    }
    if (current.value && device.value?.collectionId !== current.value) stop()
  } catch {
    if (id === revision) {
      if (!current.value) devices.value = []
      error.value = '设备列表加载失败，请刷新重试。'
      clearInterval(poll)
    }
  }
}
function stop() {
  abort?.abort()
  clearInterval(timer)
  current.value = ''
  frame.value = null
  expanded.value = false
}
async function renew(id) {
  try {
    await control(device.value.deviceId, 'renew', controlId, id)
  } catch {
    if (current.value === id) {
      stop()
      error.value = '当前控制权已失效。'
      refresh()
    }
  }
}
function receive(data) {
  if (
    data.collectionId !== current.value ||
    data.deviceId !== selected.value ||
    data.source !== device.value?.source
  )
    return
  frame.value = data
  lastFrame = Date.now()
  const { timestamp, deviceId, source, heartRate, oxygenEstimate, signalQuality, elapsedSeconds } =
    data
  rows.push([
    new Date(timestamp).toISOString(),
    deviceId,
    source,
    heartRate,
    oxygenEstimate,
    signalQuality,
  ])
  const points = trend.value.filter(([s]) => s >= elapsedSeconds - 60)
  const previous = points.at(-1)?.[0]
  if (previous != null && elapsedSeconds > previous + 1) points.push([previous + 1, null, null])
  points.push([elapsedSeconds, heartRate, oxygenEstimate])
  trend.value = points
}
async function listen(id) {
  abort = new AbortController()
  lastFrame = Date.now()
  let nextRenew = lastFrame + 15000
  timer = setInterval(() => {
    const delay = Date.now() - lastFrame
    if (delay >= 10000) {
      stop()
      error.value = '监测流已中断，请重新连接。'
      refresh()
      return
    }
    if (delay >= 3000 && frame.value)
      frame.value = { ...frame.value, state: 'DELAYED', heartRate: null, oxygenEstimate: null }
    if (Date.now() >= nextRenew) {
      nextRenew = Date.now() + 15000
      renew(id)
    }
  }, 1000)
  try {
    await subscribe(id, abort.signal, receive)
  } catch {
    if (current.value === id) error.value = '监测流已断开，请检查连接。'
  } finally {
    if (current.value === id) {
      stop()
      refresh()
    }
  }
}
async function toggle() {
  if (busy.value || !device.value) return
  revision++
  const target = device.value
  const old = current.value
  busy.value = true
  error.value = ''
  try {
    if (old) {
      await control(target.deviceId, 'release', controlId, old)
      stop()
    } else {
      if (target.source === 'REAL' || target.collectionId || rows.length) {
        await ElMessageBox.confirm(
          (target.source === 'REAL' ? '将采集指尖红光和红外信号，用于本页估算心率和血氧。' : '') +
            (target.collectionId ? '接管会停止旧页面的监测。' : '') +
            (rows.length ? '新监测将清空上一次的导出记录。' : '') +
            '是否继续？',
          '开始新的独立监测',
          { confirmButtonText: '继续', cancelButtonText: '取消' },
        )
      }
      if (disposed) return
      const id = await control(
        target.deviceId,
        target.collectionId ? 'takeover' : 'connect',
        controlId,
        target.collectionId,
      )
      if (disposed) {
        await control(target.deviceId, 'release', controlId, id)
        return
      }
      rows.length = 0
      trend.value = []
      current.value = id
      listen(id)
    }
  } catch (ex) {
    if (ex !== 'cancel' && ex !== 'close')
      error.value = ex.response?.data?.message || '连接状态已变化，请重试。'
  } finally {
    busy.value = false
    if (!disposed) refresh()
  }
}
function download() {
  const data = [
    '时间(UTC),设备,来源,心率(bpm),血氧估算(%),信号质量(0无效1较差2良好)',
    ...rows.map((row) => row.join(',')),
  ]
  const blob = new Blob(['\uFEFF', data.join('\r\n')], { type: 'text/csv;charset=utf-8' })
  const link = document.createElement('a')
  link.href = URL.createObjectURL(blob)
  link.download = 'Goffer-' + sources[rows[0][2]] + '-' + Date.now() + '.csv'
  link.click()
  setTimeout(() => URL.revokeObjectURL(link.href), 1000)
}
function startPolling() {
  clearInterval(poll)
  error.value = ''
  refresh()
  poll = setInterval(() => {
    if (!busy.value) refresh()
  }, 5000)
}
let transfer = false
onBeforeRouteLeave((to) => {
  transfer = ['/mock-interview', '/llm-mock', '/aigo-mock'].includes(to.path)
})
onMounted(startPolling)
onUnmounted(() => {
  disposed = true
  clearInterval(poll)
  const id = current.value
  stop()
  if (!transfer && id && device.value)
    control(device.value.deviceId, 'release', controlId, id).catch(() => {})
  rows.length = 0
})
</script>

<template>
  <div class="monitor">
    <div class="heading">
      <h1>硬件监测</h1>
      <el-button :icon="Download" round :disabled="!trend.length" @click="download"
        >导出 CSV</el-button
      >
    </div>
    <p>独立监测仅在当前页面保留结果，不写入面试记录。离开页面前请导出需要的数据。</p>
    <p v-if="current">
      <RouterLink to="/mock-interview">带入模拟面试 →</RouterLink>
      请在 60 秒内选择赛道并接管设备，独立监测结果不会写入面试。
    </p>
    <section class="device glass">
      <div class="badge">
        <el-icon :size="26"><Connection /></el-icon>
      </div>
      <div class="info">
        <h2>
          {{ device?.name || '暂无可用设备' }}
          <span v-if="device">{{ sources[device.source] }}</span>
        </h2>
        <p v-if="device">
          <i :class="{ online: device.online }"></i>{{ deviceState }} · {{ device.deviceId }}
        </p>
        <p v-else>请检查本地采集服务及设备登记。</p>
      </div>
      <el-select
        v-if="devices.length > 1"
        v-model="selected"
        :disabled="!!current || busy"
        style="width: 230px; max-width: 100%"
        aria-label="选择监测设备"
        @change="error = ''"
      >
        <el-option
          v-for="item in devices"
          :key="item.deviceId"
          :value="item.deviceId"
          :label="
            sources[item.source] +
            ' · ' +
            item.deviceId +
            (!item.online ? '（离线）' : item.occupied ? '（占用中）' : '')
          "
        />
      </el-select>
      <div class="controls">
        <el-button
          circle
          :icon="Refresh"
          :disabled="busy"
          aria-label="刷新设备"
          @click="startPolling"
        />
        <el-button
          round
          :type="current ? 'default' : 'primary'"
          size="large"
          :loading="busy"
          :disabled="!current && !available"
          @click="toggle"
        >
          {{
            current
              ? '断开连接'
              : device?.sessionId
                ? '面试监测中'
                : device?.collectionId
                  ? '接管连接'
                  : '连接设备'
          }}
        </el-button>
      </div>
    </section>
    <el-alert v-if="error" type="warning" :title="error" show-icon @close="error = ''" />
    <div class="metrics" aria-live="polite">
      <section>
        <p>心率</p>
        <strong class="pulse">{{ frame?.heartRate ?? '—' }}</strong> bpm
      </section>
      <section>
        <p>血氧估算</p>
        <strong class="oxygen">{{ frame?.oxygenEstimate ?? '—' }}</strong> %
      </section>
      <section>
        <p>信号状态</p>
        <strong>{{ status }}</strong>
      </section>
      <section>
        <p>监测时长</p>
        <strong>{{ elapsed }}</strong>
      </section>
    </div>
    <section>
      <div class="heading">
        <h2>监测趋势</h2>
        <p>
          <template v-if="trend.length">{{ sources[rows[0][2]] }} · {{ rows[0][1] }} · </template
          >最近 60 秒
        </p>
      </div>
      <MonitorChart v-if="trend.length" :rows="trend" />
      <div v-else class="empty">连接设备后开始监测，连续采样约 8 秒后计算读数。</div>
      <p>每次连接重新积累信号，缺失读数留空。血氧未经实物校准，仅供演示。</p>
    </section>
    <section>
      <button class="details" :aria-expanded="expanded" @click="expanded = !expanded">
        波形与设备详情 <el-icon :class="{ open: expanded }"><ArrowDown /></el-icon>
      </button>
      <template v-if="expanded">
        <p>
          {{ device?.deviceId || '—' }} · {{ sources[device?.source] || '—' }} · 固件
          {{ device?.firmware || '—' }} · 采样率 {{ frame?.sampleRate ?? '—' }} Hz · 收包
          {{ frame?.received ?? '—' }} · 丢包
          {{ frame?.lost ?? '—' }}
        </p>
        <MonitorChart v-if="wave.length" :rows="wave" raw />
        <div v-else class="empty">等待红光和红外采样</div>
      </template>
    </section>
  </div>
</template>

<style scoped>
.monitor {
  padding: 22px 0 54px;
  display: grid;
  gap: 16px;
  grid-template-columns: minmax(0, 1fr);
}
h1 {
  font-size: clamp(25px, 3vw, 32px);
}
h2,
.details {
  font-size: 18px;
  font-weight: 600;
}
p {
  font-size: 14px;
  color: var(--muted);
  line-height: 1.7;
}
section {
  padding: 22px 24px;
  background: white;
  border: 1px solid var(--line);
  border-radius: 22px;
  box-shadow: var(--shadow);
  min-width: 0;
}
.heading,
.device,
.details,
.controls,
h2 {
  display: flex;
  align-items: center;
  gap: 12px;
}
.heading,
.details {
  justify-content: space-between;
}
.details {
  width: 100%;
}
.open {
  transform: rotate(180deg);
}
.details + p {
  margin-top: 16px;
}
.device {
  flex-wrap: wrap;
}
.badge {
  display: grid;
  place-items: center;
  background: var(--blue-soft);
  border-radius: 16px;
  color: var(--blue);
  width: 52px;
  height: 52px;
}
.info {
  flex: 1;
  min-width: 190px;
}
.info p {
  margin-top: 6px;
}
.info i {
  display: inline-block;
  width: 8px;
  height: 8px;
  margin-right: 7px;
  border-radius: 50%;
  background: #aab4c2;
}
.info .online {
  background: #008d82;
}
h2 {
  flex-wrap: wrap;
  gap: 6px;
}
h2 span {
  color: #885414;
  background: #fff2cf;
  padding: 4px 9px;
  font-size: 12px;
  border-radius: 9px;
}
.controls button + button {
  margin: 0;
}
.metrics {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
  color: var(--muted);
  font-size: 13px;
}
strong {
  display: inline-block;
  color: var(--ink);
  font-size: clamp(19px, 2vw, 26px);
  margin-top: 10px;
  font-variant-numeric: tabular-nums;
}
.pulse {
  color: var(--blue);
}
.oxygen {
  color: #008d82;
}
.empty {
  padding: 60px 10px;
  text-align: center;
  color: var(--muted);
  font-size: 14px;
}
@media (max-width: 820px) {
  .metrics {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 10px;
  }
  section {
    padding: 16px;
  }
}
@media (max-width: 560px) {
  .controls {
    width: 100%;
    justify-content: flex-end;
  }
  .controls button + button {
    flex: 1;
  }
  .badge {
    display: none;
  }
  .monitor {
    gap: 12px;
  }
  .metrics section {
    padding: 14px 11px;
  }
}
</style>
