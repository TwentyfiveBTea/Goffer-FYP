<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { Search, Timer } from '@element-plus/icons-vue'
import { jobs, listDocuments, searchKnowledge } from '@/apis/knowledge'
import MarkdownMessage from '@/components/MarkdownMessage.vue'

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 按面试岗位测试知识检索并核对切片来源
 */
const query = ref('')
const job = ref('BACKEND')
const category = ref('')
const topK = ref(3)
const threshold = ref(0.5)
const documents = ref([])
const categoryError = ref(false)
const pending = ref(false)
const error = ref('')
const result = ref(null)
const categories = computed(() => [
  ...new Set(
    documents.value
      .filter((d) => d.active && (d.jobDirection === job.value || d.jobDirection === 'COMMON'))
      .map((d) => d.category),
  ),
])
const valid = computed(
  () => query.value.trim() && Number.isInteger(topK.value) && Number.isFinite(threshold.value),
)

onMounted(async () => {
  try {
    documents.value = await listDocuments()
  } catch {
    categoryError.value = true
  }
})
watch(job, () => {
  category.value = ''
})
watch([query, job, category, topK, threshold], () => {
  result.value = null
  error.value = ''
})

async function search() {
  if (!valid.value || pending.value) return
  error.value = ''
  result.value = null
  pending.value = true
  try {
    result.value = await searchKnowledge({
      query: query.value.trim(),
      jobDirection: job.value,
      category: category.value || null,
      topK: topK.value,
      threshold: threshold.value,
    })
  } catch (ex) {
    error.value = ex.message
  } finally {
    pending.value = false
  }
}
</script>

<template>
  <h1>检索测试</h1>
  <section>
    <el-form label-position="top" :disabled="pending" @submit.prevent="search">
      <el-form-item label="面试问题">
        <el-input
          v-model="query"
          type="textarea"
          :rows="3"
          maxlength="2048"
          show-word-limit
          placeholder="输入面试问题或候选人的回答"
          @keydown.ctrl.enter.prevent="search"
          @keydown.meta.enter.prevent="search"
        />
      </el-form-item>
      <div class="filters">
        <el-form-item label="适用岗位">
          <el-select v-model="job" aria-label="适用岗位">
            <el-option v-for="(label, value) in jobs" :key="value" :value="value" :label="label" />
          </el-select>
        </el-form-item>
        <el-form-item label="一级分类">
          <el-select
            v-model="category"
            clearable
            filterable
            placeholder="全部分类"
            aria-label="一级分类"
          >
            <el-option v-for="item in categories" :key="item" :value="item" :label="item" />
          </el-select>
        </el-form-item>
        <el-form-item label="返回条数 · Top K">
          <el-input-number
            v-model="topK"
            :min="1"
            :max="20"
            :precision="0"
            controls-position="right"
          />
        </el-form-item>
        <el-form-item label="最低相似度">
          <el-input-number
            v-model="threshold"
            :min="-1"
            :max="1"
            :step="0.05"
            :precision="2"
            controls-position="right"
          />
        </el-form-item>
      </div>
      <p v-if="categoryError">分类列表加载失败，仍可按岗位检索。</p>
      <div class="actions">
        <p>
          {{
            job === 'COMMON' ? '仅检索通用知识' : '检索' + jobs[job] + '及通用知识'
          }}。有候选切片时将调用向量模型，可能产生费用。
        </p>
        <el-button
          type="primary"
          :icon="Search"
          :disabled="!valid"
          :loading="pending"
          native-type="submit"
          >开始检索</el-button
        >
      </div>
    </el-form>
  </section>
  <div aria-live="polite">
    <div class="summary">
      <h2>
        检索结果<span v-if="result"> · {{ result.items.length }} 条</span>
      </h2>
      <span v-if="result"
        ><el-icon><Timer /></el-icon> {{ result.elapsedMs }} ms</span
      >
    </div>
    <el-alert v-if="error" type="error" :title="error" :closable="false" show-icon />
    <section v-else-if="!result?.items.length" class="empty">
      <template v-if="pending">正在检索生效切片…</template>
      <template v-else-if="!result"
        >输入问题后，可在这里核对命中内容、来源版本和余弦相似度。</template
      >
      <template v-else-if="!result.searchable"
        >当前范围没有可检索的切片，请检查岗位、分类及文档生效状态。</template
      >
      <template v-else>没有符合条件的切片，请尝试降低相似度阈值或检查向量维度。</template>
    </section>
    <template v-else>
      <section v-for="(hit, index) in result.items" :key="hit.id" class="hit">
        <div class="heading">
          <h3>
            <span>{{ index + 1 }}.</span> {{ hit.title || '未命名切片' }}
          </h3>
          <span class="score">相似度 {{ hit.similarity.toFixed(4) }}</span>
        </div>
        <p>
          {{ jobs[hit.jobDirection] }} · {{ hit.category
          }}{{ hit.subCategory ? ' / ' + hit.subCategory : '' }} · {{ hit.name }} · v{{
            hit.version
          }}
        </p>
        <MarkdownMessage :text="hit.content" />
        <p v-if="hit.truncated">仅展示用于面试参考的前 1500 个字符。</p>
      </section>
    </template>
  </div>
</template>

<style scoped>
h1 {
  font-size: 26px;
  margin-bottom: 24px;
}
h2 {
  font-size: 18px;
}
section {
  padding: clamp(16px, 2vw, 30px);
  background: white;
  border: 1px solid var(--line);
  border-radius: 20px;
  box-shadow: var(--shadow);
}
.filters {
  display: grid;
  grid-template-columns: 1fr 1.4fr 1fr 1fr;
  gap: 14px;
}
.filters > * {
  min-width: 0;
}
.el-input-number {
  width: 100%;
}
.actions,
.heading,
.summary,
.summary > span {
  display: flex;
  align-items: center;
  gap: 10px;
  justify-content: space-between;
}
.actions .el-button {
  height: 40px;
  padding: 0 22px;
}
p,
.summary > span,
.empty {
  font-size: 14px;
  color: var(--muted);
  line-height: 1.7;
}
.summary {
  margin: 28px 0 14px;
}
.empty {
  text-align: center;
  padding: 46px 20px;
}
.hit {
  margin-bottom: 14px;
  overflow-wrap: anywhere;
}
.hit p {
  margin: 8px 0 16px;
}
h3 {
  font-size: 17px;
}
h3 span,
.score {
  color: var(--blue);
}
.score {
  background: var(--blue-soft);
  border-radius: 8px;
  padding: 5px 10px;
  font-size: 13px;
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}
@media (max-width: 1000px) {
  .filters {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 600px) {
  .actions,
  .heading {
    align-items: stretch;
    flex-direction: column;
  }
  .score {
    align-self: flex-start;
  }
  .filters {
    gap: 0 10px;
  }
}
</style>
