<script setup>
import { computed } from 'vue'
import { renderMarkdown } from '@/utils/markdown'

const props = defineProps({ text: String })
const html = computed(() => renderMarkdown(props.text))
</script>

<template>
  <div class="markdown-message" v-html="html"></div>
</template>

<style scoped>
.markdown-message {
  min-width: 0;
  max-width: 100%;
  white-space: normal;
  word-break: normal;
  overflow-wrap: anywhere;
  text-align: left;
}
.markdown-message :deep(:is(p, ul, ol, pre, blockquote, hr, .markdown-table)) {
  margin: 0.85em 0;
}
.markdown-message :deep(:is(h1, h2, h3, h4, h5, h6)) {
  margin: 1.25em 0 0.55em;
  font-size: 1.05em;
  line-height: 1.45;
  font-weight: 650;
}
.markdown-message :deep(h1) {
  font-size: 1.4em;
}
.markdown-message :deep(h2) {
  font-size: 1.25em;
}
.markdown-message :deep(h3) {
  font-size: 1.13em;
}
.markdown-message :deep(strong) {
  font-weight: 650;
}
.markdown-message :deep(:is(ul, ol)) {
  padding-inline-start: 1.6em;
}
.markdown-message :deep(li + li),
.markdown-message :deep(li > :is(ul, ol, p)) {
  margin: 0.3em 0 0;
}
.markdown-message :deep(li::marker) {
  color: var(--blue);
  font-weight: 600;
}
.markdown-message :deep(a) {
  color: var(--blue);
  text-decoration: underline;
  text-underline-offset: 0.2em;
}
.markdown-message :deep(hr) {
  border: 0;
  border-top: 1px solid var(--line);
}
.markdown-message :deep(blockquote) {
  padding: 0.1em 1em;
  border-left: 3px solid #91bfff;
  color: var(--muted);
}
.markdown-message :deep(code) {
  font:
    0.9em/1.65 ui-monospace,
    Menlo,
    Consolas,
    monospace;
}
.markdown-message :deep(:not(pre) > code) {
  padding: 0.15em 0.35em;
  border-radius: 5px;
  background: var(--blue-soft);
  color: #15559c;
}
.markdown-message :deep(pre) {
  padding: 0.9em 1.1em;
  border-radius: 12px;
  background: #192335;
  color: #eef5ff;
  white-space: pre;
  overflow-x: auto;
  line-height: 1.5;
  tab-size: 4;
}
.markdown-message :deep(.markdown-table) {
  overflow-x: auto;
  border: 1px solid var(--line);
  border-radius: 12px;
}
.markdown-message :deep(table) {
  width: 100%;
  border-collapse: separate;
  border-spacing: 0;
  font-size: 0.94em;
}
.markdown-message :deep(:is(th, td)) {
  min-width: 6em;
  padding: 0.6em 0.85em;
  text-align: left;
  vertical-align: top;
}
.markdown-message :deep(th) {
  background: var(--blue-soft);
  color: #345170;
  font-weight: 600;
}
.markdown-message :deep(td) {
  border-top: 1px solid var(--line);
}
.markdown-message :deep(:first-child) {
  margin-top: 0;
}
.markdown-message :deep(:last-child) {
  margin-bottom: 0;
}
</style>
