<script setup>
import { Box, Cpu } from '@element-plus/icons-vue'

defineProps({ selected: { type: String, required: true } })
defineEmits(['select'])
</script>

<template>
  <div class="track-picker glass" role="group" aria-label="面试方向">
    <button
      type="button"
      :aria-pressed="selected === '/llm-mock'"
      @click="$emit('select', '/llm-mock')"
    >
      <el-icon><Box /></el-icon>大模型应用开发
    </button>
    <button
      type="button"
      :aria-pressed="selected === '/aigo-mock'"
      @click="$emit('select', '/aigo-mock')"
    >
      <el-icon><Cpu /></el-icon>算法与数据结构
    </button>
  </div>
</template>

<style scoped>
.track-picker {
  display: inline-flex;
  max-width: 100%;
  border-radius: 60px;
  padding: 5px;
  gap: 4px;
}
button {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  padding: 13px 20px;
  border-radius: 60px;
  color: var(--muted);
  white-space: nowrap;
  font-weight: 500;
}
.el-icon {
  font-size: 18px;
}
button:hover {
  color: var(--blue);
}
button[aria-pressed='true'] {
  color: var(--blue);
  background: var(--blue-soft);
  box-shadow: inset 0 0 0 1px #789aca29;
}
@media (max-width: 540px) {
  button {
    padding: 12px 10px;
    font-size: 13px;
    gap: 5px;
  }
  .el-icon {
    font-size: 16px;
  }
}
@media (max-width: 357px) {
  button {
    padding: 10px 6px;
  }
  .el-icon {
    display: none;
  }
}
</style>
