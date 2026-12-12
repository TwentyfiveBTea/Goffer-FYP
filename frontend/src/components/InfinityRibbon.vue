<script setup>
import { onMounted, onUnmounted, ref } from 'vue'

const canvas = ref(null)
let frame
let observer
const motion = window.matchMedia('(prefers-reduced-motion: reduce)')
let visible = false

// Draw a family of twisted curves around a figure eight, in a fixed coordinate space.
function draw(time = 0) {
  const ctx = canvas.value.getContext('2d')
  if (!ctx) return
  ctx.clearRect(0, 0, 1072, 488)
  ctx.save()
  ctx.setTransform(2, 0, 0, 2, 536, 244)
  const gradient = ctx.createLinearGradient(-235, -70, 225, 95)
  const colors = ['#0a49ca', '#1488ff', '#52c8ff', '#5c77f1', '#253eb9', '#8f9cff', '#4cc8fd']
  colors.forEach((color, index) => gradient.addColorStop(index / (colors.length - 1), color))
  ctx.strokeStyle = gradient
  const { sin, cos, PI } = Math
  const twist = 0.22 * sin(time) + 0.55
  for (let j = 0; j <= 90; j++) {
    const phase = (j / 90) * PI * 2
    ctx.beginPath()
    for (let i = 0; i <= 240; i++) {
      const a = (2 * PI * i) / 240
      const u = phase + a * 2 + 0.48 * sin(time + a)
      const radius = 22 + 10 * sin(a * 2 + time * 0.5)
      const x = (202 + radius * cos(u)) * cos(a) + 17 * sin(u) * sin(a)
      const y =
        81 * sin(a * 2) +
        radius * sin(u + twist) +
        11 * cos(phase + a * 2) * sin(a) +
        6 * sin(a * 3 + time)
      ctx.lineTo(x, y)
    }
    ctx.globalAlpha = 0.21 + 0.54 * cos(phase + 0.2) ** 8
    ctx.lineWidth = 0.8 + 0.46 * cos(phase)
    ctx.stroke()
  }
  ctx.restore()
}

let last = 0
function animate(now) {
  if (now - last >= 50) {
    draw(now / 2000)
    last = now
  }
  frame = requestAnimationFrame(animate)
}

function updateMotion() {
  cancelAnimationFrame(frame)
  if (visible && !motion.matches) frame = requestAnimationFrame(animate)
}

onMounted(() => {
  draw()
  observer = new IntersectionObserver(([entry]) => {
    visible = entry.isIntersecting
    updateMotion()
  })
  observer.observe(canvas.value)
  motion.addEventListener('change', updateMotion)
})
onUnmounted(() => {
  observer?.disconnect()
  motion.removeEventListener('change', updateMotion)
  cancelAnimationFrame(frame)
})
</script>

<template>
  <canvas ref="canvas" class="ribbon" width="1072" height="488" aria-hidden="true" />
</template>

<style scoped>
.ribbon {
  display: block;
  width: min(100%, 660px, 67vh);
  height: auto;
  pointer-events: none;
}
</style>
