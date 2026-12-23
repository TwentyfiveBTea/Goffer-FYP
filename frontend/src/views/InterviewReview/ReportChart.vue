<script setup>
/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/23
 * @Description: 单场能力雷达及按题号标记的生理曲线，SVG 适配打印
 */
import { onMounted, onBeforeUnmount, ref, watch } from 'vue'
import * as echarts from 'echarts'
const props = defineProps({ report: { type: Object, required: true }, radar: Boolean })
const host = ref()
let chart, observer
const elapsed = (ms) =>
  [Math.floor(ms / 60000), Math.floor(ms / 1000) % 60]
    .map((n) => String(n).padStart(2, '0'))
    .join(':')
function draw() {
  render()
  const svg = host.value.querySelector('svg')
  if (svg) svg.setAttribute('viewBox', '0 0 ' + chart.getWidth() + ' ' + chart.getHeight())
}
function render() {
  const r = props.report
  const entries = Object.entries(r.scores || {})
  if (props.radar) {
    chart.setOption(
      {
        animation: false,
        radar: {
          radius: '59%',
          splitNumber: 4,
          axisName: {
            color: '#344560',
            fontSize: 11,
            formatter: (name) => name.replace(/(.{5})/g, '$1\n').trim(),
          },
          indicator: entries.map(([name]) => ({ name, max: 100 })),
        },
        series: [
          {
            type: 'radar',
            color: '#2659ce',
            areaStyle: { opacity: 0.15 },
            data: [entries.map(([, value]) => value)],
          },
        ],
      },
      true,
    )
    return
  }
  const metrics = [
    ['heart', '心率', 'bpm', '#255adb'],
    ['oxygen', '血氧估算', '%', '#008572'],
  ].filter(([key]) => r[key])
  const series = metrics.map(([key, name, , color], i) => {
    const data = []
    for (const p of r.points) {
      if (p.gap) data.push([p.time - r.start, null])
      data.push([p.time - r.start, p[key]])
    }
    return {
      name,
      type: 'line',
      yAxisIndex: i,
      data,
      showSymbol: true,
      symbolSize: data.length < 60 ? 4 : 2,
      connectNulls: false,
      color,
      markLine: i
        ? undefined
        : {
            silent: true,
            symbol: 'none',
            lineStyle: { color: '#9aabc4', type: 'dashed' },
            data: r.questions.map((q, j) => ({
              xAxis: q.start - r.start,
              label: {
                show: r.questions.length < 16 && host.value.clientWidth > 540,
                formatter: 'Q' + (j + 1),
                color: '#506280',
              },
            })),
          },
    }
  })
  chart.setOption(
    {
      animation: false,
      tooltip: {
        trigger: 'axis',
        renderMode: 'richText',
        valueFormatter: (v) => (v == null ? '—' : Number(v).toFixed(1)),
      },
      legend: { bottom: 0 },
      grid: { left: 48, right: 44, top: 54, bottom: 60 },
      xAxis: {
        type: 'value',
        min: 0,
        max: Math.max(1, r.end - r.start),
        splitNumber: host.value.clientWidth < 500 ? 3 : 7,
        axisLabel: { formatter: elapsed, hideOverlap: true },
      },
      yAxis: metrics.map(([, , unit, color]) => ({
        type: 'value',
        scale: true,
        name: unit,
        nameGap: 29,
        axisLabel: { color },
        splitNumber: 4,
      })),
      series,
    },
    true,
  )
}
onMounted(() => {
  chart = echarts.init(host.value, null, { renderer: 'svg' })
  draw()
  observer = new ResizeObserver(() => {
    chart.resize()
    draw()
  })
  observer.observe(host.value)
})
watch(() => props.report, draw)
onBeforeUnmount(() => {
  observer?.disconnect()
  chart?.dispose()
})
</script>
<template>
  <div
    ref="host"
    class="plot"
    role="img"
    :aria-label="radar ? '能力雷达图' : '按面试时间排列的生理趋势'"
  ></div>
</template>
<style scoped>
.plot {
  height: 285px;
  min-width: 0;
  width: 100%;
}
</style>
