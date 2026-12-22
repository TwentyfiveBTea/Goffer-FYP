<script setup>
/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: 面试可选监测、设备接管与本次测量状态
 */
import { computed, onBeforeUnmount, ref, shallowRef } from 'vue'
import { control, listDevices, subscribe } from '@/apis/hardware'

const props = defineProps({ session: String, ensureSession: { type: Function, required: true } })
const emit = defineEmits(['connected', 'ended'])
const devices = ref([])
const selected = ref('')
const target = computed(() => devices.value.find((item) => item.deviceId === selected.value))
const expanded = ref(false)
const busy = ref(false)
const error = ref('')
const active = shallowRef(null)
const frame = shallowRef(null)
const source = { REPLAY: '模拟回放', REAL: '实体设备' }
const labels = { WARMING: '积累信号', DELAYED: '数据延迟', ERROR: '采样异常', OFFLINE: '设备离线' }
const status = computed(() =>
  !frame.value
    ? '等待信号'
    : labels[frame.value.state] || ['信号无效', '信号较差', '信号良好'][frame.value.signalQuality],
)
let disposed = false
let generation = 0

function unavailable(item) {
  return (
    !item.online ||
    (item.occupied && (!item.collectionId || (item.sessionId && item.sessionId !== props.session)))
  )
}

async function open() {
  if (active.value || busy.value || disposed) return
  busy.value = true
  expanded.value = true
  error.value = ''
  try {
    devices.value = await listDevices(props.session)
    selected.value =
      (
        devices.value.find((d) => d.collectionId && !unavailable(d)) ||
        devices.value.find((d) => !unavailable(d)) ||
        devices.value[0]
      )?.deviceId || ''
  } catch {
    devices.value = []
    error.value = '无法获取可用设备，可继续面试。'
  } finally {
    busy.value = false
  }
}

function release(task) {
  return control(task.deviceId, 'release', task.key, task.id, task.session).catch(() => {})
}

function disconnect() {
  generation++
  const task = active.value
  if (!task) return
  active.value = null
  frame.value = null
  clearInterval(task.timer)
  task.abort.abort()
  void release(task)
}

function lost(task, message) {
  if (active.value !== task) return
  // 已被接管或评分结束，旧页面不再续期。
  active.value = null
  frame.value = null
  clearInterval(task.timer)
  task.abort.abort()
  error.value = message
}

async function listen(task) {
  let last = Date.now()
  let renewAt = last + 15000
  task.timer = setInterval(() => {
    const now = Date.now()
    if (now - last >= 10000) {
      disconnect()
      error.value = '数据流中断，可重新连接。'
      return
    }
    if (now - last >= 3000) frame.value = { state: 'DELAYED' }
    if (now >= renewAt) {
      renewAt = now + 15000
      control(task.deviceId, 'renew', task.key, task.id, task.session).catch(() =>
        lost(task, '连接已失效'),
      )
    }
  }, 1000)
  try {
    await subscribe(
      task.id,
      task.abort.signal,
      (data) => {
        if (
          active.value === task &&
          data.collectionId === task.id &&
          data.deviceId === task.deviceId &&
          data.source === task.source
        ) {
          last = Date.now()
          frame.value = data
        }
      },
      task.session,
    )
    if (active.value === task) emit('ended')
    lost(task, '监测已结束')
  } catch {
    if (active.value === task) {
      disconnect()
      error.value = '监测中断，可继续面试。'
    }
  }
}

async function connect() {
  const device = target.value
  if (!device || unavailable(device) || busy.value) return
  const ticket = ++generation
  busy.value = true
  error.value = ''
  try {
    const session = await props.ensureSession()
    if (disposed || ticket !== generation) return
    const key = crypto.randomUUID()
    const id = await control(
      device.deviceId,
      device.collectionId ? 'takeover' : 'connect',
      key,
      device.collectionId,
      session,
    )
    const task = {
      id,
      key,
      session,
      source: device.source,
      deviceId: device.deviceId,
      abort: new AbortController(),
    }
    if (disposed || ticket !== generation) {
      await release(task)
      return
    }
    active.value = task
    expanded.value = false
    emit('connected')
    void listen(task)
  } catch {
    error.value = '设备或面试状态已变化，请刷新重试。'
  } finally {
    busy.value = false
  }
}

defineExpose({ disconnect, open })
onBeforeUnmount(() => {
  disposed = true
  disconnect()
})
</script>

<template>
  <section class="sensor">
    <div v-if="active" class="line">
      <strong :class="{ replay: active.source === 'REPLAY' }">{{ source[active.source] }}</strong>
      <span>{{ status }}</span>
      <span
        >心率 <b>{{ frame?.heartRate ?? '—' }}</b> bpm</span
      >
      <span
        >血氧估算 <b>{{ frame?.oxygenEstimate ?? '—' }}</b> %</span
      >
      <el-button link type="danger" @click="disconnect">断开监测</el-button>
    </div>
    <template v-else>
      <div class="line">
        <span>{{ error || '生理监测 · 可选' }}</span>
        <el-button
          link
          type="primary"
          :disabled="busy"
          @click="expanded ? (expanded = false) : open()"
          >{{ expanded ? '收起' : '选择设备' }}</el-button
        >
      </div>
      <template v-if="expanded">
        <div class="line">
          <el-select
            v-model="selected"
            aria-label="面试监测设备"
            :disabled="busy"
            placeholder="暂无可用设备"
          >
            <el-option
              v-for="d in devices"
              :key="d.deviceId"
              :label="
                source[d.source] +
                ' · ' +
                d.deviceId +
                (!d.online ? '（离线）' : unavailable(d) ? '（占用中）' : '')
              "
              :value="d.deviceId"
              :disabled="!!unavailable(d)"
            />
          </el-select>
          <el-button link :disabled="busy" @click="open">刷新</el-button>
          <el-button
            round
            size="small"
            type="primary"
            :loading="busy"
            :disabled="!target || !!unavailable(target)"
            @click="connect"
            >{{ target?.collectionId ? '接管并监测' : '连接并监测' }}</el-button
          >
        </div>
        <p>
          <template v-if="target?.collectionId">接管将结束原采集并重新计时。</template
          >本场仅可绑定一台设备。连接后保存设备、来源、时间、心率、血氧估算及信号质量，用于本人复盘。波形仅短时处理，测量不参与评分。
        </p>
      </template>
    </template>
  </section>
</template>

<style scoped>
.sensor {
  background: var(--blue-soft);
  border-radius: 14px;
  padding: 9px 15px;
  margin: 0 0 12px;
  color: var(--muted);
  font-size: 14px;
}
.line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 18px;
}
.line + .line {
  margin: 10px 0;
}
.el-select {
  flex: 1;
  min-width: min(100%, 215px);
}
.line .el-button:last-child {
  margin-left: auto;
}
strong,
b {
  color: var(--blue);
}
.replay {
  color: #946106;
}
p {
  font-size: 13px;
  line-height: 1.6;
  margin: 0;
}
@media (max-width: 550px) {
  .sensor {
    padding: 8px 10px;
    font-size: 13px;
    max-height: 34dvh;
    overflow: auto;
  }
  .line {
    gap: 6px 12px;
  }
  .el-select {
    flex-basis: 100%;
  }
}
</style>
