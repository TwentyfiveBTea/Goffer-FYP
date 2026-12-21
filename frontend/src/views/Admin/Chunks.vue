<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRouter, onBeforeRouteLeave } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Search, Document } from '@element-plus/icons-vue'
import { jobs, listDocuments, listChunks, getChunkContent, saveChunk } from '@/apis/knowledge'
import { useAdminStore } from '@/stores/modules/admin'
import MarkdownMessage from '@/components/MarkdownMessage.vue'

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 生效知识切片筛选、Markdown 查看及单题版本编辑
 */
const router = useRouter()
const admin = useAdminStore()
const keyword = ref('')
const job = ref('')
const documentId = ref('')
const documents = ref([])
const page = ref(1)
const total = ref(0)
const rows = ref([])
const error = ref('')
const loading = ref(false)
const saving = ref(false)
const form = ref(null)
const original = ref('')
const editing = ref(false)
const current = ref(null)
const options = computed(() =>
  documents.value.filter((d) => d.active && (!job.value || d.jobDirection === job.value)),
)
let revision = 0
let timer

async function load() {
  clearTimeout(timer)
  const request = ++revision
  error.value = ''
  loading.value = true
  try {
    const data = await listChunks({
      keyword: keyword.value.trim(),
      job: job.value || undefined,
      documentId: documentId.value || undefined,
      page: page.value,
      size: 10,
    })
    if (request !== revision) return
    total.value = data.total
    rows.value = data.items
  } catch (ex) {
    if (request === revision) error.value = ex.message
  } finally {
    if (request === revision) loading.value = false
  }
}

function filter(resetDocument = false) {
  if (resetDocument) documentId.value = ''
  page.value = 1
  load()
}
function search() {
  clearTimeout(timer)
  timer = setTimeout(() => filter(), 250)
}

async function init() {
  try {
    documents.value = await listDocuments()
    await load()
  } catch (ex) {
    error.value = ex.message
  }
}
onMounted(init)
onUnmounted(() => {
  clearTimeout(timer)
  revision++
})

async function open(row = null, edit = true) {
  if (loading.value) return
  loading.value = true
  try {
    const content = row ? await getChunkContent(row.id) : ''
    current.value = row
    editing.value = edit
    form.value = {
      jobDirection: row?.jobDirection || '',
      category: row?.category || '',
      subCategory: row?.subCategory || '',
      title: row?.title || '',
      content,
    }
    original.value = JSON.stringify(form.value)
  } catch (ex) {
    ElMessage.error(ex.message)
    await init()
  } finally {
    loading.value = false
  }
}

async function confirm(message, title, action) {
  try {
    await ElMessageBox.confirm(message, title, {
      confirmButtonText: action,
      cancelButtonText: '取消',
      type: 'warning',
    })
    return true
  } catch {
    return false
  }
}

async function canClose() {
  if (!form.value || !admin.token) return true
  if (saving.value) return false
  return (
    original.value === JSON.stringify(form.value) ||
    (await confirm('尚未提交的修改会丢失。', '放弃修改？', '放弃修改'))
  )
}
async function close() {
  if (await canClose()) form.value = null
}
onBeforeRouteLeave(canClose)

async function submit() {
  if (saving.value) return
  const data = form.value
  if (!data.jobDirection || !data.category.trim() || !data.title.trim() || !data.content.trim()) {
    return ElMessage.warning('请选择岗位并填写一级分类、题目和正文')
  }
  if (
    !(await confirm(
      '确认后将创建新版本并自动调用向量模型，可能产生费用。全部成功后才会替换生效版本。',
      '确认提交并向量化？',
      '确认提交',
    ))
  )
    return
  saving.value = true
  try {
    const id = await saveChunk(current.value?.id, data)
    form.value = null
    ElMessage.success('新版本已提交导入')
    await router.push({ path: '/admin/knowledge/tasks', query: { document: id } })
  } catch (ex) {
    ElMessage.error(ex.message)
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div class="heading">
    <h1>知识切片</h1>
    <el-button type="primary" :icon="Plus" @click="open()">手动录入</el-button>
  </div>
  <section v-loading="loading">
    <div class="filters">
      <el-input
        v-model="keyword"
        :prefix-icon="Search"
        clearable
        maxlength="255"
        placeholder="搜索分类、题目或正文"
        @input="search"
        @keyup.enter="filter()"
      />
      <el-select
        v-model="job"
        clearable
        placeholder="全部岗位"
        aria-label="按岗位筛选"
        @change="filter(true)"
      >
        <el-option v-for="(label, value) in jobs" :key="value" :value="value" :label="label" />
      </el-select>
      <el-select
        v-model="documentId"
        clearable
        filterable
        placeholder="全部来源文档"
        aria-label="按文档筛选"
        @change="filter()"
      >
        <el-option
          v-for="doc in options"
          :key="doc.id"
          :value="doc.id"
          :label="doc.name + ' · v' + doc.version"
        />
      </el-select>
    </div>
    <div class="summary">已生效 · 共 {{ total }} 个切片</div>
    <div v-if="error" class="empty">
      {{ error }} <el-button link type="primary" @click="init">重新加载</el-button>
    </div>
    <template v-else>
      <article v-for="row in rows" :key="row.id">
        <div class="info">
          <div class="meta">
            <el-tag size="small" round>{{ jobs[row.jobDirection] }}</el-tag>
            <span>{{ row.category }}{{ row.subCategory ? ' / ' + row.subCategory : '' }}</span>
            <el-tag v-if="row.manual || row.edited" type="info" size="small" round>{{
              row.manual ? '手动录入' : '已手改'
            }}</el-tag>
          </div>
          <button class="title" @click="open(row, false)">{{ row.title }}</button>
          <p>{{ row.excerpt }}</p>
          <div class="source">
            <el-icon><Document /></el-icon>{{ row.name }} · v{{ row.version }} ·
            {{ row.characters }} 字符
          </div>
        </div>
        <div class="actions">
          <el-button link type="primary" @click="open(row, false)">查看</el-button>
          <el-button link type="primary" @click="open(row)">编辑</el-button>
        </div>
      </article>
      <div v-if="!loading && !rows.length" class="empty">
        <template v-if="keyword || job || documentId">暂无匹配的切片，请调整筛选条件</template>
        <template v-else
          ><h3>暂无生效切片</h3>
          <p>可手动录入单题，或在文档管理中导入 Markdown 文档。</p>
          <el-button @click="router.push('/admin/knowledge/documents')"
            >前往文档管理</el-button
          ></template
        >
      </div>
      <el-pagination
        v-model:current-page="page"
        hide-on-single-page
        :total="total"
        :pager-count="5"
        layout="prev, pager, next"
        @current-change="load"
      />
    </template>
  </section>
  <el-dialog
    :model-value="!!form"
    :title="!current ? '手动录入' : editing ? '编辑切片' : '查看切片'"
    width="min(1020px,96vw)"
    top="5vh"
    :close-on-click-modal="false"
    :before-close="close"
  >
    <div v-if="form" class="body">
      <div v-if="editing" class="fields">
        <label
          >适用岗位<el-select
            v-model="form.jobDirection"
            aria-label="适用岗位"
            placeholder="请选择岗位"
            :disabled="!!current"
          >
            <el-option
              v-for="(label, key) in jobs"
              :key="key"
              :label="label"
              :value="key"
            /> </el-select
        ></label>
        <label
          >一级分类<el-input
            v-model="form.category"
            aria-label="一级分类"
            placeholder="如 Java 集合"
            maxlength="255"
            :disabled="!!current"
        /></label>
        <label
          >子分类<el-input
            v-model="form.subCategory"
            aria-label="子分类"
            placeholder="选填"
            maxlength="255"
        /></label>
        <label class="full"
          >题目<el-input
            v-model="form.title"
            aria-label="题目"
            placeholder="请输入题目"
            maxlength="8192"
        /></label>
      </div>
      <template v-else
        ><p>{{ jobs[current.jobDirection] }} · {{ current.name }} · v{{ current.version }}</p>
        <h2>{{ form.title }}</h2></template
      >
      <div class="panes" :class="{ split: editing }">
        <textarea
          v-if="editing"
          v-model="form.content"
          aria-label="切片正文"
          spellcheck="false"
          placeholder="请输入 Markdown 正文"
        />
        <div class="render">
          <MarkdownMessage v-if="form.content" :text="form.content" /><span v-else>实时预览</span>
        </div>
      </div>
    </div>
    <template #footer>
      <div class="footer">
        <small v-if="editing">{{
          current ? '保存为新版本，原版本可回滚' : '按岗位和一级分类归入手动录入文档'
        }}</small>
        <div>
          <el-button :disabled="saving" @click="close">关闭</el-button>
          <el-button v-if="editing" type="primary" :loading="saving" @click="submit"
            >保存并向量化</el-button
          >
          <el-button v-else type="primary" @click="editing = true">编辑切片</el-button>
        </div>
      </div>
    </template>
  </el-dialog>
</template>
<style scoped>
.heading,
article,
.footer,
.meta,
.source {
  display: flex;
  align-items: center;
  gap: 12px;
}
.heading,
article {
  justify-content: space-between;
}
.heading {
  margin-bottom: 24px;
}
h1 {
  font-size: 26px;
}
.heading .el-button {
  height: 42px;
  padding: 0 20px;
}
section {
  padding: clamp(16px, 2vw, 30px);
  background: white;
  border: 1px solid var(--line);
  box-shadow: var(--shadow);
  border-radius: 20px;
}
.filters,
.fields {
  display: grid;
  grid-template-columns: 2fr 1fr 1.4fr;
  gap: 12px;
}
.filters > * {
  min-width: 0;
}
.summary,
.meta,
.source,
small,
p,
.empty,
.render > span {
  color: var(--muted);
}
.summary,
.meta,
.source {
  font-size: 13px;
  flex-wrap: wrap;
  overflow-wrap: anywhere;
}
.summary {
  margin: 22px 0 10px;
}
article {
  border-top: 1px solid var(--line);
  padding: 20px 0;
}
.meta {
  gap: 8px;
}
.info {
  min-width: 0;
  flex: 1;
}
.title {
  font-size: 17px;
  font-weight: 600;
  text-align: left;
  margin-top: 9px;
  overflow-wrap: anywhere;
}
.title:hover {
  color: var(--blue);
}
p {
  margin: 5px 0 10px;
}
.info p {
  white-space: nowrap;
  text-overflow: ellipsis;
  overflow: hidden;
  font-size: 14px;
}
.source {
  gap: 6px;
}
.empty {
  padding: 68px 0;
  text-align: center;
}
.empty p {
  margin: 12px 0 18px;
}
.el-pagination {
  justify-content: flex-end;
  margin-top: 18px;
}
.body {
  max-height: 69vh;
  overflow: auto;
  padding: 2px;
}
.fields {
  grid-template-columns: repeat(3, minmax(0, 1fr));
  margin-bottom: 16px;
}
label {
  display: grid;
  gap: 6px;
  min-width: 0;
}
.full {
  grid-column: 1/-1;
}
h2 {
  overflow-wrap: anywhere;
  margin-bottom: 16px;
}
.panes {
  display: grid;
  border: 1px solid var(--line);
  border-radius: 14px;
  overflow: hidden;
}
.split {
  grid-template-columns: 1fr 1fr;
}
.panes > * {
  min-width: 0;
  padding: 16px;
  overflow: auto;
  max-height: 42vh;
}
textarea {
  border: 0;
  outline-offset: -3px;
  resize: none;
  background: #f6f9ff;
  font: 14px/1.6 monospace;
  height: 38vh;
}
.footer {
  justify-content: flex-end;
  flex-wrap: wrap;
}
small {
  margin-right: auto;
}
@media (max-width: 700px) {
  .filters,
  .fields {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .filters > :first-child,
  .fields > :first-child {
    grid-column: 1/-1;
  }
  article {
    display: block;
  }
  .actions {
    margin-top: 12px;
    text-align: right;
  }
  .split {
    grid-template-columns: 1fr;
  }
  .split > * {
    height: 24vh;
  }
}
</style>
