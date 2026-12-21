<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh, Search } from '@element-plus/icons-vue'
import { cancelImport, listImportTasks, listTaskChunks, retryImport } from '@/apis/knowledge'

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 知识导入进度、切片结果及取消重试操作
 */
const route = useRoute()
const router = useRouter()
const rows = ref([])
const loading = ref(false)
const error = ref('')
const search = ref('')
const filter = ref('all')
const detailId = ref('')
const chunks = ref([])
const failedOnly = ref(false)
const page = ref(1)
const chunkPage = ref(1)
const pending = ref('')
let timer
let disposed = false
let revision = 0
const labels = {
  PENDING: '等待中',
  RUNNING: '导入中',
  COMPLETED: '已完成',
  PARTIAL_FAILURE: '部分失败',
  FAILED: '失败',
  CANCELLED: '已取消',
}
const chunkLabels = { PENDING: '未处理', READY: '成功', FAILED: '失败' }
const active = (row) => ['PENDING', 'RUNNING'].includes(row.status)
const failed = (row) => ['PARTIAL_FAILURE', 'FAILED'].includes(row.status)
const type = (row) =>
  failed(row)
    ? 'danger'
    : row.status === 'COMPLETED'
      ? 'success'
      : row.status === 'RUNNING'
        ? 'primary'
        : 'info'
const visible = computed(() =>
  rows.value.filter(
    (row) =>
      (!route.query.document || row.documentId === route.query.document) &&
      row.name.toLowerCase().includes(search.value.trim().toLowerCase()),
  ),
)
const groups = computed(() => [
  { key: 'all', name: '全部', rows: visible.value },
  { key: 'working', name: '进行中', rows: visible.value.filter(active) },
  { key: 'failed', name: '失败', rows: visible.value.filter(failed) },
  { key: 'done', name: '已完成', rows: visible.value.filter((r) => r.status === 'COMPLETED') },
  { key: 'cancelled', name: '已取消', rows: visible.value.filter((r) => r.status === 'CANCELLED') },
])
const filtered = computed(() => groups.value.find((g) => g.key === filter.value).rows)
const detail = computed(() => rows.value.find((r) => r.id === detailId.value))
const selectedChunks = computed(() =>
  chunks.value.filter((c) => !failedOnly.value || c.status === 'FAILED'),
)
const date = (value) => (value ? new Date(value).toLocaleString('zh-CN', { hour12: false }) : '—')
const percent = (row) =>
  row.total ? Math.floor((100 * (row.success + row.failed)) / row.total) : 0

async function refresh(manual = false) {
  clearTimeout(timer)
  const current = ++revision
  if (manual) loading.value = true
  try {
    const result = await listImportTasks()
    if (disposed || current !== revision) return
    rows.value = result
    error.value = ''
    if (detailId.value) {
      const id = detailId.value
      if (!detail.value?.latest) {
        detailId.value = ''
      } else {
        const list = await listTaskChunks(id)
        if (current === revision && detailId.value === id) chunks.value = list
      }
    }
  } catch (ex) {
    if (current === revision) error.value = ex.message
  } finally {
    if (!disposed && current === revision) {
      loading.value = false
      if (rows.value.some(active) || error.value)
        timer = setTimeout(refresh, error.value ? 5000 : 2000)
    }
  }
}

function selectFilter(key) {
  filter.value = key
  page.value = 1
}

function inspect(row) {
  detailId.value = row.id
  chunks.value = []
  chunkPage.value = 1
  failedOnly.value = false
  refresh()
}

async function change(row) {
  const cancel = active(row)
  const label = cancel ? '取消任务' : '重试'
  try {
    await ElMessageBox.confirm(
      cancel
        ? '已完成的切片会保留，当前生效版本不受影响。'
        : '仅处理尚未成功的切片，可能产生模型费用。全部成功后自动发布。',
      label + ' · ' + row.name + ' v' + row.version,
      { confirmButtonText: label, cancelButtonText: '返回', type: 'warning' },
    )
  } catch {
    return
  }
  pending.value = row.id
  try {
    if (cancel) await cancelImport(row.id)
    else await retryImport(row.id)
    ElMessage.success(cancel ? '任务已取消' : '已创建重试任务')
    page.value = 1
    filter.value = 'all'
  } catch (ex) {
    ElMessage.error(ex.message)
  } finally {
    pending.value = ''
    refresh()
  }
}

onMounted(() => refresh(true))
onUnmounted(() => {
  disposed = true
  clearTimeout(timer)
})
</script>

<template>
  <div class="heading">
    <h1>导入任务</h1>
    <el-button :icon="Refresh" :loading="loading" @click="refresh(true)">刷新</el-button>
  </div>
  <section>
    <div class="tools">
      <div class="filters">
        <button
          v-for="group in groups"
          :key="group.key"
          :aria-pressed="group.key === filter"
          @click="selectFilter(group.key)"
        >
          {{ group.name }} <span>{{ group.rows.length }}</span>
        </button>
      </div>
      <el-input
        v-model="search"
        :prefix-icon="Search"
        placeholder="搜索文档名称"
        clearable
        @input="page = 1"
      />
    </div>
    <div v-if="route.query.document" class="notice">
      当前仅显示所选文档版本
      <el-button link type="primary" @click="router.replace({ path: route.path })"
        >查看全部任务</el-button
      >
    </div>
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <div v-loading="loading" class="records">
      <div class="task-row column-labels" aria-hidden="true">
        <span>文档版本</span><span>状态</span><span>切片处理进度</span><span>提交时间</span
        ><span>操作</span>
      </div>
      <article
        v-for="row in filtered.slice((page - 1) * 10, page * 10)"
        :key="row.id"
        class="task-row"
      >
        <div class="version">
          <strong>{{ row.name }}</strong> <small>v{{ row.version }}</small>
          <div v-if="row.error" class="reason" :class="{ failed: failed(row) }">
            {{ row.error }}
          </div>
        </div>
        <div class="status">
          <el-tag round :type="type(row)">{{ labels[row.status] }}</el-tag>
        </div>
        <div class="progress">
          <el-progress
            :percentage="percent(row)"
            :show-text="false"
            :stroke-width="7"
            :color="
              failed(row)
                ? '#c95535'
                : row.status === 'COMPLETED'
                  ? '#239370'
                  : row.status === 'CANCELLED'
                    ? '#9aa9bd'
                    : '#1479de'
            "
          />
          <div class="counts">
            成功 {{ row.success }} · 失败 {{ row.failed }} · 共 {{ row.total }}
          </div>
        </div>
        <time :datetime="row.createdAt">{{ date(row.createdAt) }}</time>
        <div class="actions">
          <el-button v-if="row.latest" link type="primary" @click="inspect(row)">详情</el-button>
          <small v-else>历史记录</small>
          <el-button
            v-if="active(row) || row.retryable"
            link
            :disabled="!!pending"
            :type="active(row) ? 'danger' : 'primary'"
            @click="change(row)"
            >{{ active(row) ? '取消' : '重试' }}</el-button
          >
        </div>
      </article>
      <p v-if="!loading && !filtered.length" class="empty">
        {{ rows.length ? '暂无匹配任务' : '暂无导入任务，请在文档管理中确认导入草稿' }}
      </p>
    </div>
    <el-pagination
      v-model:current-page="page"
      hide-on-single-page
      :total="filtered.length"
      layout="prev, pager, next"
      :pager-count="5"
    />
  </section>
  <el-dialog
    :model-value="!!detailId"
    title="任务详情"
    width="min(820px,96vw)"
    top="6vh"
    @close="detailId = ''"
  >
    <template v-if="detail">
      <h3>{{ detail.name }} · v{{ detail.version }} · {{ labels[detail.status] }}</h3>
      <p>开始于 {{ date(detail.startedAt) }}　结束于 {{ date(detail.finishedAt) }}</p>
      <el-alert v-if="detail.error" :title="detail.error" type="warning" :closable="false" />
      <div class="tools">
        <span
          >成功 {{ detail.success }} · 失败 {{ detail.failed }} · 共 {{ detail.total }} 个切片</span
        >
        <el-checkbox v-model="failedOnly" @change="chunkPage = 1">仅看失败</el-checkbox>
      </div>
      <el-table
        :data="selectedChunks.slice((chunkPage - 1) * 20, chunkPage * 20)"
        max-height="46vh"
        empty-text="暂无对应切片"
      >
        <el-table-column label="序号" width="60"
          ><template #default="{ row }">{{ row.index + 1 }}</template></el-table-column
        >
        <el-table-column prop="title" label="切片标题" min-width="144" />
        <el-table-column label="状态" width="88"
          ><template #default="{ row }">{{ chunkLabels[row.status] }}</template></el-table-column
        >
        <el-table-column prop="error" label="失败原因" min-width="166" />
      </el-table>
      <el-pagination
        v-model:current-page="chunkPage"
        :page-size="20"
        hide-on-single-page
        :total="selectedChunks.length"
        layout="prev, pager, next"
        :pager-count="5"
      />
    </template>
  </el-dialog>
</template>

<style scoped>
.heading,
.tools,
.notice,
.filters {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}
.heading,
.tools {
  justify-content: space-between;
  margin-bottom: 20px;
}
h1 {
  font-size: 26px;
}
section {
  padding: clamp(14px, 2vw, 30px);
  border: 1px solid var(--line);
  border-radius: 20px;
  background: white;
  box-shadow: var(--shadow);
}
.filters {
  gap: 4px;
}
.filters button {
  color: var(--muted);
  padding: 8px 12px;
  font-size: 14px;
  border-radius: 10px;
}
.filters span {
  font-size: 12px;
  margin-left: 4px;
}
.filters button[aria-pressed='true'],
.filters button:hover {
  background: var(--blue-soft);
  color: var(--blue);
}
.el-input {
  width: 210px;
}
small,
.counts,
.reason,
.notice,
p {
  color: var(--muted);
  font-size: 13px;
}
p,
.notice,
.el-alert {
  margin: 10px 0 14px;
}
.counts,
.reason {
  margin-top: 6px;
  line-height: 1.55;
}
strong {
  font-weight: 550;
  color: var(--ink);
  overflow-wrap: anywhere;
}
.failed {
  color: #b83f27;
}
.el-pagination {
  justify-content: flex-end;
  margin-top: 16px;
}
:deep(.el-table__cell) {
  padding: 16px 0;
}
.task-row {
  display: grid;
  grid-template-columns: minmax(150px, 1.4fr) 86px minmax(154px, 1fr) 154px 92px;
  align-items: center;
  gap: 16px;
  padding: 18px 6px;
  border-bottom: 1px solid var(--line);
  font-size: 14px;
}
.column-labels {
  padding-block: 12px;
  color: var(--muted);
  font-weight: 550;
}
.actions {
  text-align: right;
}
.empty {
  text-align: center;
  padding: 34px 0;
}
@media (max-width: 1100px) {
  .task-row {
    grid-template-columns: minmax(0, 1fr) auto;
    gap: 12px;
  }
  .column-labels {
    display: none;
  }
  .progress {
    grid-column: 1/-1;
  }
  time {
    font-size: 13px;
    color: var(--muted);
  }
  .status {
    justify-self: end;
  }
}
@media (max-width: 700px) {
  .filters button {
    padding: 6px;
  }
  .el-input {
    width: 100%;
  }
}
</style>
