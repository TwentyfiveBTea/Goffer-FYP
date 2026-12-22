<script setup>
import { onMounted, onUnmounted, ref, watch } from 'vue'
import * as echarts from 'echarts'

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: 独立监测趋势和短时原始波形，缺失读数保留断点
 */
const props = defineProps({ rows: { type: Array, required: true }, raw: Boolean })
const container = ref()
let chart
let observer

function draw() {
  if (!chart) return
  const names = props.raw ? ['RED', 'IR'] : ['心率 (bpm)', '血氧估算 (%)']
  const colors = props.raw ? ['#dd5769', '#7554c8'] : ['#0872db', '#008d82']
  const data = props.rows
  const end = data.at(-1)?.[0] || 60
  chart.setOption({
    animation: false,
    color: colors,
    grid: { left: 48, right: 48, top: 45, bottom: 32 },
    tooltip: { trigger: 'axis', renderMode: 'richText', confine: true },
    legend: { top: 3, itemHeight: 8, itemWidth: 18, textStyle: { color: '#52677e' } },
    xAxis: {
      type: 'value',
      min: props.raw ? 0 : Math.max(0, end - 60),
      max: props.raw ? 10 : Math.max(60, end),
      splitNumber: 4,
      axisLabel: { formatter: '{value}s', color: '#627085' },
      splitLine: { show: false },
      axisLine: { lineStyle: { color: '#dfe7f0' } },
    },
    yAxis: names.map((name, i) => ({
      type: 'value',
      scale: true,
      splitNumber: 3,
      splitLine: { show: !i, lineStyle: { color: '#e8eef5', type: 'dashed' } },
      axisLabel: { color: colors[i], hideOverlap: true },
    })),
    series: names.map((name, i) => ({
      name,
      type: 'line',
      yAxisIndex: i,
      showSymbol: !props.raw,
      symbolSize: 4,
      connectNulls: false,
      data: data.map((row) => [row[0], row[i + 1]]),
    })),
  })
}
onMounted(() => {
  chart = echarts.init(container.value)
  observer = new ResizeObserver(() => chart.resize())
  observer.observe(container.value)
  draw()
})
watch(() => props.rows, draw)
onUnmounted(() => {
  observer?.disconnect()
  chart?.dispose()
})
</script>

<template>
  <div
    ref="container"
    class="chart"
    role="img"
    :aria-label="raw ? '最近十秒红光及红外波形' : '最近一分钟心率和血氧估算趋势'"
  ></div>
</template>
<style scoped>
.chart {
  height: 230px;
  min-width: 0;
}
</style>
