<script setup>
import { computed, ref, watch } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import { useAdminStore } from '@/stores/modules/admin'
import { ElMessage, ElMessageBox } from 'element-plus'
import { jobs, previewDocuments, saveDraft } from '@/apis/knowledge'
import MarkdownMessage from '@/components/MarkdownMessage.vue'

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 逐份核对岗位、原文和切片，确认后保存草稿
 */
const props = defineProps({ items: { type: Array, required: true } })
const emit = defineEmits(['close', 'saved'])
const queue = ref([...props.items])
const selected = ref(0)
const current = computed(() => queue.value[selected.value])
const index = ref(0)
const chunk = computed(() => current.value?.chunks[index.value])
const tab = ref('chunks')
const busy = ref(false)
const questions = computed(
  () => new Set(current.value.chunks.map((c) => c.question).filter(Boolean)).size,
)
const kept = computed(() => current.value.chunks.length - current.value.excluded.size)
const dirty = computed(() => current.value.source !== current.value.markdown)
const content = computed({
  get: () => current.value.edits[index.value] ?? chunk.value?.content,
  set: (value) => {
    if (value === chunk.value.content) delete current.value.edits[index.value]
    else current.value.edits[index.value] = value
  },
})

watch(
  current,
  async (item) => {
    if (!item) return
    index.value = 0
    tab.value = 'chunks'
    if (item.markdown == null) {
      const text = await item.file.text()
      item.markdown = text
    }
    if (item.source == null) item.source = item.markdown
  },
  { immediate: true },
)

async function confirm(message) {
  try {
    await ElMessageBox.confirm(message, '请确认', {
      confirmButtonText: '继续',
      cancelButtonText: '取消',
      type: 'warning',
    })
    return true
  } catch {
    return false
  }
}

async function closePreview() {
  if (await canClose()) emit('close')
}

async function canClose() {
  return (
    !busy.value &&
    (current.value.readOnly ||
      (await confirm('关闭后将丢弃尚未保存的预览和修改，已保存的草稿不受影响。')))
  )
}
const admin = useAdminStore()
onBeforeRouteLeave(() => !admin.token || canClose())

function revise() {
  tab.value = 'source'
  current.value.readOnly = false
  current.value.revising = true
}

function toggle() {
  const excluded = current.value.excluded
  if (excluded.has(index.value)) excluded.delete(index.value)
  else excluded.add(index.value)
}

async function recut() {
  const item = current.value
  if (
    (item.revising || item.excluded.size || Object.keys(item.edits).length) &&
    !(await confirm(
      '重新切分将按原文生成全新预览，不沿用单独编辑或排除的切片。已保存版本不受影响。',
    ))
  )
    return
  busy.value = true
  try {
    const file = new File([item.source], item.name, { type: 'text/markdown' })
    if (file.size > 10 * 1024 ** 2) throw new Error('单份文档不能超过 10 MiB')
    const [preview] = await previewDocuments([file])
    Object.assign(item, {
      file,
      markdown: item.source,
      chunks: preview.chunks,
      edits: {},
      excluded: new Set(),
      readOnly: false,
      revising: false,
    })
    index.value = 0
    tab.value = 'chunks'
  } catch (error) {
    ElMessage.error(error.message)
  } finally {
    busy.value = false
  }
}

async function save() {
  const item = current.value
  if (!item.category.trim() || !item.jobDirection)
    return ElMessage.warning('请填写一级分类并确认适用岗位')
  if (Object.entries(item.edits).some(([i, text]) => !item.excluded.has(Number(i)) && !text.trim()))
    return ElMessage.warning('切片正文不能为空')
  busy.value = true
  try {
    let result = await saveDraft(item)
    while (result.confirmation) {
      if (!(await confirm(result.message))) return
      result = await saveDraft(item, result.confirmation)
    }
    ElMessage.success(result.message)
    emit('saved')
    if (queue.value.length === 1) return emit('close')
    queue.value.splice(selected.value, 1)
    selected.value = Math.min(selected.value, queue.value.length - 1)
  } catch (error) {
    ElMessage.error(error.message)
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <el-dialog
    :model-value="true"
    :title="current.readOnly ? '查看文档' : '核对文档'"
    width="min(1120px, 96vw)"
    top="4vh"
    :close-on-click-modal="false"
    :before-close="closePreview"
  >
    <div v-loading="busy" class="preview">
      <div class="fields">
        <label
          >文档（{{ selected + 1 }} / {{ queue.length }}）
          <el-select v-model="selected" :disabled="queue.length === 1" aria-label="选择文档">
            <el-option v-for="(item, i) in queue" :key="i" :label="item.name" :value="i" />
          </el-select>
        </label>
        <label
          >一级分类<el-input
            v-model="current.category"
            :disabled="current.readOnly"
            maxlength="255"
            aria-label="一级分类"
        /></label>
        <label
          >适用岗位<el-select
            v-model="current.jobDirection"
            aria-label="适用岗位"
            placeholder="请确认岗位"
            :disabled="current.readOnly"
          >
            <el-option
              v-for="(label, value) in jobs"
              :key="value"
              :label="label"
              :value="value"
            /> </el-select
        ></label>
      </div>
      <div class="tools">
        <el-radio-group v-model="tab" aria-label="预览方式">
          <el-radio-button value="chunks">知识切片</el-radio-button>
          <el-radio-button value="source">Markdown 原文</el-radio-button>
        </el-radio-group>
        <span
          ><template v-if="!current.readOnly">{{ questions }} 题 · </template>保留 {{ kept }} /
          {{ current.chunks.length }} 个切片</span
        >
      </div>
      <div v-if="tab === 'source'" class="panes source">
        <textarea
          v-model="current.source"
          aria-label="Markdown 原文"
          spellcheck="false"
          :readonly="current.readOnly"
        />
        <div class="render"><MarkdownMessage :text="current.source" /></div>
      </div>
      <div v-else-if="chunk" class="panes">
        <div class="outline">
          <button
            v-for="(part, i) in current.chunks"
            :key="i"
            :class="{ chosen: index === i, excluded: current.excluded.has(i) }"
            @click="index = i"
          >
            <small
              >{{ i + 1 }} · {{ part.subCategory || '未分类' }}
              {{
                current.excluded.has(i)
                  ? ' · 已排除'
                  : current.edits[i] !== undefined
                    ? ' · 已修改'
                    : ''
              }}</small
            >
            <span>{{ part.title }}</span>
          </button>
        </div>
        <article>
          <div class="tools">
            <h3>{{ chunk.title }}</h3>
            <el-button v-if="!current.readOnly" link type="primary" @click="toggle">{{
              current.excluded.has(index) ? '恢复切片' : '排除此片'
            }}</el-button>
          </div>
          <el-input
            v-if="!current.readOnly"
            v-model="content"
            type="textarea"
            :rows="6"
            :disabled="current.excluded.has(index)"
            aria-label="切片正文"
          />
          <MarkdownMessage :text="content" />
        </article>
      </div>
      <el-empty v-else description="暂无有效切片，请检查原文标题和段落长度" />
    </div>
    <template #footer>
      <div class="tools footer">
        <span>{{
          current.readOnly
            ? '原文与已保存切片分别展示'
            : '保存草稿不会向量化或发布，切片修改不改变原文'
        }}</span>
        <div class="actions">
          <el-button @click="closePreview" :disabled="busy">关闭</el-button>
          <el-button v-if="current.readOnly && !current.manual" @click="revise"
            >编辑为新版本</el-button
          >
          <template v-else-if="!current.readOnly">
            <el-button
              v-if="dirty || current.revising"
              type="primary"
              :disabled="busy"
              @click="recut"
              >重新切分</el-button
            >
            <el-button v-else type="primary" :disabled="busy || !kept" @click="save">{{
              queue.length > 1 ? '保存并继续' : '保存草稿'
            }}</el-button>
          </template>
        </div>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.preview {
  max-height: 70vh;
  overflow: auto;
  padding: 2px;
}
.fields {
  display: grid;
  grid-template-columns: 2fr 1.4fr 1fr;
  gap: 16px;
}
label {
  display: grid;
  gap: 6px;
  min-width: 0;
  color: var(--muted);
}
.tools {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin: 18px 0 12px;
}
.tools span {
  color: var(--muted);
  font-size: 13px;
}
.panes {
  display: grid;
  grid-template-columns: 30% 1fr;
  border: 1px solid var(--line);
  border-radius: 14px;
  overflow: hidden;
  height: clamp(260px, 48vh, 600px);
}
.panes > * {
  min-width: 0;
  overflow: auto;
  padding: 18px;
}
.outline {
  background: #f7faff;
  padding: 8px;
  border-right: 1px solid var(--line);
}
.outline button {
  display: grid;
  width: 100%;
  text-align: left;
  gap: 3px;
  border-radius: 9px;
  padding: 12px;
}
.outline button:hover {
  background: #eef3fa;
}
.outline .chosen {
  background: var(--blue-soft);
  color: var(--blue);
}
.outline span,
small {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
small {
  color: var(--muted);
}
.excluded span {
  text-decoration: line-through;
  color: var(--muted);
}
article .tools {
  margin-top: 0;
}
h3 {
  overflow-wrap: anywhere;
  color: var(--ink);
}
.source {
  grid-template-columns: 1fr 1fr;
}
textarea {
  border: none;
  resize: none;
  background: #f7faff;
  font: 14px/1.65 monospace;
  outline-offset: -3px;
}
.footer {
  margin: 0;
  text-align: left;
}
@media (max-width: 700px) {
  .fields {
    grid-template-columns: 1fr 1fr;
    gap: 8px;
  }
  label:first-child {
    grid-column: 1/-1;
  }
  .tools {
    flex-wrap: wrap;
  }
  .panes {
    grid-template-columns: 1fr;
    grid-template-rows: 33% 1fr;
  }
  .footer {
    justify-content: flex-end;
  }
}
</style>
