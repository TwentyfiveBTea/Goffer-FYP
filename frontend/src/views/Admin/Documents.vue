<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useRouter } from 'vue-router'
import { Document, UploadFilled, Search, Upload } from '@element-plus/icons-vue'
import {
  getDocument,
  jobs,
  listDocuments,
  previewDocuments,
  submitImport,
  setDocumentActive,
  setDocumentDeleted,
} from '@/apis/knowledge'
import DocumentPreview from './DocumentPreview.vue'

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 知识库文档列表、文件选择及版本查看
 */
const router = useRouter()
const documents = ref([])
const recycle = ref(false)
const queue = ref([])
const input = ref()
const loading = ref(false)
const error = ref('')
const search = ref('')
const dragging = ref(false)
const states = { DRAFT: '草稿', PROCESSING: '处理中', READY: '就绪', FAILED: '失败' }
const filtered = computed(() =>
  documents.value.filter((item) =>
    [item.name, item.category, jobs[item.jobDirection]].some((text) =>
      text.toLowerCase().includes(search.value.trim().toLowerCase()),
    ),
  ),
)

async function refresh() {
  loading.value = true
  error.value = ''
  try {
    documents.value = await listDocuments(recycle.value)
  } catch (ex) {
    error.value = ex.message
  } finally {
    loading.value = false
  }
}

async function selectFiles(files) {
  dragging.value = false
  const batch = Array.from(files)
  input.value.value = ''
  if (loading.value || !batch.length) return
  if (batch.length > 20 || batch.reduce((sum, file) => sum + file.size, 0) > 50 * 1024 ** 2) {
    return ElMessage.warning('每批最多 20 份，合计不能超过 50 MiB')
  }
  const invalid = batch.find(
    (file) => !/\.md$/i.test(file.name) || !file.size || file.size > 10 * 1024 ** 2,
  )
  if (invalid) return ElMessage.warning(invalid.name + ' 需为非空 .md 文件，且不超过 10 MiB')
  loading.value = true
  try {
    const previews = await previewDocuments(batch)
    queue.value = previews.map((item, index) => ({
      ...item,
      file: batch[index],
      jobDirection: '',
      excluded: new Set(),
      edits: {},
    }))
  } catch (ex) {
    ElMessage.error(ex.message)
  } finally {
    loading.value = false
  }
}

async function openDocument(row) {
  loading.value = true
  try {
    const detail = await getDocument(row.id)
    queue.value = [
      {
        ...detail,
        manual: row.manual,
        jobDirection: row.jobDirection,
        readOnly: true,
        excluded: new Set(),
        edits: {},
      },
    ]
  } catch (ex) {
    ElMessage.error(ex.message)
  } finally {
    loading.value = false
  }
}

function viewTasks(row) {
  router.push({ path: '/admin/knowledge/tasks', query: { document: row.id } })
}

async function changeDeleted(row) {
  const deleting = !recycle.value
  try {
    await ElMessageBox.confirm(
      deleting
        ? '该版本将移入回收站并停止参与检索。原文、切片和向量均会保留。'
        : '恢复后不会自动发布，当前生效版本保持不变。',
      row.name + ' · v' + row.version,
      {
        confirmButtonText: deleting ? '移入回收站' : '恢复文档',
        cancelButtonText: '取消',
        type: 'warning',
      },
    )
  } catch {
    return
  }
  loading.value = true
  try {
    await setDocumentDeleted(row.id, deleting)
    ElMessage.success(deleting ? '已移入回收站' : '文档已恢复')
  } catch (ex) {
    ElMessage.error(ex.message)
  } finally {
    await refresh()
  }
}

function switchList() {
  recycle.value = !recycle.value
  search.value = ''
  refresh()
}

async function manage(row) {
  if (loading.value) return
  if (['PROCESSING', 'FAILED'].includes(row.status)) return viewTasks(row)
  const importing = row.status === 'DRAFT'
  const action = importing ? '确认导入' : row.active ? '停用' : '启用'
  const warning = importing && row.replacesEdits ? '发布后将替换现有手工修改，旧版仍可回滚。' : ''
  const description = importing
    ? '将调用向量模型处理未复用的切片，可能产生费用。全部成功后自动替换同组生效版本，关闭页面不影响任务。'
    : row.active
      ? '停用后该文档将不再参与检索，历史版本仍会保留。'
      : '将切换至此版本，同组原生效版本会停用。无需重新生成向量。'
  try {
    await ElMessageBox.confirm(
      warning + description,
      action + ' · ' + row.name + ' v' + row.version,
      {
        confirmButtonText: action,
        cancelButtonText: '取消',
        type: 'warning',
      },
    )
  } catch {
    return
  }
  loading.value = true
  try {
    if (importing) {
      await submitImport(row.id)
      ElMessage.success('已提交导入任务')
      viewTasks(row)
    } else {
      await setDocumentActive(row.id, !row.active)
      ElMessage.success('版本已' + action)
      await refresh()
    }
  } catch (ex) {
    ElMessage.error(ex.message)
    await refresh()
  } finally {
    loading.value = false
  }
}

onMounted(refresh)
</script>

<template>
  <div class="heading">
    <h1>{{ recycle ? '文档回收站' : '文档管理' }}</h1>
    <div>
      <el-button :disabled="loading" @click="switchList">{{
        recycle ? '返回文档' : '回收站'
      }}</el-button>
      <el-button
        v-if="!recycle"
        type="primary"
        :icon="Upload"
        :disabled="loading"
        @click="input.click()"
        >上传文档</el-button
      >
    </div>
  </div>
  <input
    ref="input"
    type="file"
    multiple
    accept=".md"
    hidden
    @change="selectFiles($event.target.files)"
  />
  <section v-loading="loading" class="library">
    <div v-if="error" class="blank">
      <p>{{ error }}</p>
      <el-button @click="refresh">重新加载</el-button>
    </div>
    <template v-else>
      <button
        v-if="!recycle"
        class="drop"
        :class="{ dragging, large: !documents.length }"
        @click="input.click()"
        @dragover.prevent="dragging = true"
        @dragleave="dragging = false"
        @drop.prevent="selectFiles($event.dataTransfer.files)"
      >
        <el-icon><UploadFilled /></el-icon>
        <span
          ><strong>拖放 Markdown 文档到这里，或<em>选择文件</em></strong>
          <small
            >仅支持 UTF-8 编码的 .md 文件 · 单份 ≤ 10 MiB · 每批 ≤ 20 份，共 ≤ 50 MiB</small
          ></span
        >
      </button>
      <div class="tools">
        <h2>
          文档版本 <span>{{ filtered.length }}</span>
        </h2>
        <el-input
          v-model="search"
          clearable
          :prefix-icon="Search"
          placeholder="搜索文档、分类或岗位"
          aria-label="搜索文档、分类或岗位"
        />
      </div>
      <el-table
        :data="filtered"
        row-key="id"
        :empty-text="
          search ? '没有匹配的文档' : recycle ? '回收站为空' : '尚未保存文档，上传后可先预览切片'
        "
      >
        <el-table-column label="文档名称" min-width="200" show-overflow-tooltip>
          <template #default="{ row }"
            ><button class="name" :disabled="recycle" @click="openDocument(row)">
              <el-icon><Document /></el-icon>{{ row.name }}{{ row.edited ? ' · 已手改' : '' }}
            </button></template
          >
        </el-table-column>
        <el-table-column prop="category" label="一级分类" min-width="112" show-overflow-tooltip />
        <el-table-column label="岗位" width="72"
          ><template #default="{ row }">{{ jobs[row.jobDirection] }}</template></el-table-column
        >
        <el-table-column label="版本" width="66"
          ><template #default="{ row }">v{{ row.version }}</template></el-table-column
        >
        <el-table-column prop="chunkCount" label="切片" width="72" />
        <el-table-column label="状态" width="92"
          ><template #default="{ row }"
            ><el-tag
              round
              :type="row.active ? 'success' : row.status === 'FAILED' ? 'danger' : 'info'"
              >{{ row.active ? '生效中' : states[row.status] }}</el-tag
            ></template
          ></el-table-column
        >
        <el-table-column label="保存时间" width="166"
          ><template #default="{ row }">{{
            new Date(row.createdAt).toLocaleString('zh-CN', { hour12: false })
          }}</template></el-table-column
        >
        <el-table-column fixed="right" :width="recycle ? 82 : 182" label="操作"
          ><template #default="{ row }"
            ><template v-if="!recycle"
              ><el-button link type="primary" @click="openDocument(row)">查看</el-button>
              <el-button link type="primary" @click="manage(row)">{{
                row.status === 'DRAFT'
                  ? '确认导入'
                  : row.status === 'READY'
                    ? row.active
                      ? '停用'
                      : '启用'
                    : '查看任务'
              }}</el-button></template
            >
            <el-button link :type="recycle ? 'primary' : 'danger'" @click="changeDeleted(row)">{{
              recycle ? '恢复' : '删除'
            }}</el-button>
          </template></el-table-column
        >
      </el-table>
    </template>
  </section>
  <DocumentPreview v-if="queue.length" :items="queue" @close="queue = []" @saved="refresh" />
</template>

<style scoped>
.heading,
.tools,
.drop,
.name {
  display: flex;
  align-items: center;
}
.heading,
.tools {
  justify-content: space-between;
  gap: 12px;
}
.heading {
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 24px;
}
h1 {
  font-size: 26px;
}
.heading .el-button {
  height: 42px;
  padding: 0 20px;
}
.library {
  padding: clamp(14px, 2vw, 30px);
  border: 1px solid var(--line);
  border-radius: 20px;
  background: white;
  box-shadow: var(--shadow);
  min-height: 330px;
}
.drop {
  width: 100%;
  border: 1px dashed #a4c8ef;
  background: #f5faff;
  gap: 18px;
  justify-content: center;
  border-radius: 14px;
  padding: 25px 12px;
  text-align: left;
}
.drop > * {
  pointer-events: none;
}
.drop.large {
  flex-direction: column;
  text-align: center;
  min-height: 230px;
}
.drop.dragging,
.drop:hover {
  background: #e9f4ff;
  border-color: var(--blue);
}
.drop .el-icon {
  color: #3287e6;
  font-size: 40px;
}
.large .el-icon {
  font-size: 56px;
}
strong {
  font-weight: 550;
}
em {
  color: var(--blue);
  font-style: normal;
}
small {
  display: block;
  margin-top: 6px;
  color: var(--muted);
  font-size: 13px;
}
.tools {
  margin: 28px 0 14px;
}
.tools .el-input {
  max-width: min(60%, 260px);
}
h2 {
  font-size: 17px;
}
h2 span {
  color: var(--muted);
  font-size: 14px;
  font-weight: 450;
}
.name {
  gap: 6px;
  color: var(--blue);
  max-width: 100%;
}
.blank {
  display: grid;
  gap: 18px;
  justify-content: center;
  padding: 64px;
}
@media (max-width: 600px) {
  .drop {
    flex-direction: column;
    text-align: center;
  }
  .tools {
    flex-wrap: wrap;
  }
  .tools .el-input {
    max-width: 100%;
  }
}
</style>
