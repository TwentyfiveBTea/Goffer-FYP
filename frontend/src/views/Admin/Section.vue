<script setup>
import { useRoute } from 'vue-router'

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 知识库各模块接入前的占位内容
 */
const route = useRoute()
</script>

<template>
  <h1>{{ route.meta.title }}</h1>
  <section>
    <svg viewBox="0 0 200 144" width="184" fill="none" aria-hidden="true">
      <ellipse cx="100" cy="127" rx="78" ry="7" fill="#eef5ff" />
      <path d="M38 106 99 78l63 28-62 25Z" fill="#bad9ff" />
      <path d="m38 91 61-28 63 28-62 25Z" fill="#deedff" stroke="#8ebef6" />
      <path d="M38 76 99 48l63 28-62 25Z" fill="#f4f9ff" stroke="#8ebef6" />
      <g transform="rotate(10 100 56)">
        <rect
          x="71"
          y="16"
          width="58"
          height="72"
          rx="8"
          fill="white"
          stroke="#619fec"
          stroke-width="2"
        />
        <path d="M84 34h16" stroke="#0069d4" stroke-width="5" stroke-linecap="round" />
        <path
          d="M84 49h32M84 59h32M84 69h20"
          stroke="#acd2ff"
          stroke-width="4"
          stroke-linecap="round"
        />
      </g>
      <path
        d="M39 39h12m-6-6v12m108-20h8m-4-4v8"
        stroke="#599efa"
        stroke-width="2"
        stroke-linecap="round"
      />
    </svg>
    <h2>{{ route.meta.title }}即将开放</h2>
    <p>{{ route.meta.description }}</p>
  </section>
</template>

<style scoped>
h1 {
  font-size: 26px;
  margin-bottom: 24px;
}
section {
  border-radius: 20px;
  border: 1px solid var(--line);
  background: white;
  box-shadow: var(--shadow);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  text-align: center;
  min-height: clamp(320px, 55vh, 620px);
  padding: 28px;
}
h2 {
  margin: 24px 0 10px;
  font-size: 19px;
}
p {
  color: var(--muted);
  font-size: 14px;
}
</style>
