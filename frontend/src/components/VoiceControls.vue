<script setup>
import { Close, VideoPause, VideoPlay } from '@element-plus/icons-vue'
defineProps({ paused: Boolean })
defineEmits(['exit', 'toggle'])
</script>

<template>
  <div class="voice-controls glass" :class="{ paused }">
    <div role="status">
      <span class="wave" aria-hidden="true"><i v-for="n in 5" :key="n" /></span>
      {{ paused ? '已暂停' : '正在聆听…' }}
    </div>
    <button type="button" @click="$emit('toggle')">
      <el-icon><VideoPlay v-if="paused" /><VideoPause v-else /></el-icon>
      {{ paused ? '继续' : '暂停' }}
    </button>
    <button type="button" class="exit" @click="$emit('exit')">
      <el-icon><Close /></el-icon>退出
    </button>
  </div>
</template>

<style scoped>
.voice-controls,
button,
[role='status'],
.wave {
  display: flex;
  align-items: center;
}
.voice-controls {
  width: min(100%, 490px);
  border-radius: 36px;
  padding: 10px;
  gap: 8px;
  margin: 0 auto;
}
[role='status'] {
  margin: 0 auto;
  gap: 10px;
  color: var(--blue);
  font-weight: 550;
}
button {
  padding: 12px 18px;
  gap: 5px;
  border-radius: 30px;
  background: var(--blue-soft);
  color: var(--blue);
}
button:hover {
  background: #ddebff;
}
.exit {
  color: #b22332;
  background: #fff0f1;
}
.exit:hover {
  background: #ffdde1;
}
.el-icon {
  font-size: 20px;
}
.wave {
  height: 26px;
  gap: 3px;
}
i {
  width: 3px;
  height: 20px;
  background: currentColor;
  border-radius: 10px;
  animation: pulse 0.72s alternate ease-in-out infinite;
}
i:nth-child(2n) {
  animation-delay: -0.35s;
}
i:nth-child(3n) {
  animation-delay: -0.6s;
}
.paused i {
  animation: none;
  height: 4px;
}
@keyframes pulse {
  from {
    transform: scaleY(0.2);
  }
  to {
    transform: scaleY(1.2);
  }
}
@media (max-width: 500px) {
  .voice-controls {
    padding: 7px;
    gap: 5px;
    font-size: 13px;
  }
  button {
    padding: 12px 9px;
  }
  .el-icon {
    font-size: 16px;
  }
  .wave {
    gap: 2px;
  }
}
</style>
