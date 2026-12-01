<template>
  <div style="max-width:960px;margin:0 auto">
    <!-- 提问框 -->
    <el-card>
      <template #header><b>💬 问知识库</b> <span style="font-size:12px;color:#888">—— Agent 检索 wiki 后作答，每条结论带引用</span></template>
      <el-input v-model="question" type="textarea" :rows="3"
                placeholder="问点什么，比如：知识编译和 RAG 的本质区别是什么？"
                @keydown.enter.ctrl="ask" />
      <div style="margin-top:8px;display:flex;gap:8px;align-items:center">
        <el-button type="primary" :loading="busy" @click="ask">{{ busy ? '思考中…（约 1 分钟）' : '提问（Ctrl+Enter）' }}</el-button>
        <el-button v-if="resp" @click="saveOpen = true">沉淀为综论页</el-button>
        <span v-if="resp" style="font-size:12px;color:#888">
          {{ resp.status }} · {{ resp.iterations }} 轮 · {{ resp.totalTokens }} tokens · 引用 {{ resp.citedPages.length }} 页
        </span>
      </div>
    </el-card>

    <!-- 回答 -->
    <el-card v-if="resp" style="margin-top:12px">
      <template #header><b>回答</b></template>
      <MarkdownView :content="resp.answer" @wikilink="openPage" />
      <el-divider />
      <b>引用来源（点击查看）：</b>
      <el-tag v-for="c in resp.citedPages" :key="c" style="margin:2px;cursor:pointer"
              type="success" @click="openPage(c)">{{ c }}</el-tag>
      <span v-if="!resp.citedPages.length" style="color:#888">（本次回答无可追溯引用——注意甄别）</span>
    </el-card>

    <!-- 历史 -->
    <el-card v-if="history.length" style="margin-top:12px">
      <template #header><b>最近提问</b></template>
      <el-tag v-for="h in history" :key="h.id" style="margin:2px;cursor:pointer"
              @click="question = h.question">{{ h.question.slice(0, 28) }}…</el-tag>
    </el-card>

    <!-- 引用页抽屉 -->
    <el-drawer v-model="drawer" size="50%" :title="page?.page?.title">
      <MarkdownView v-if="page" :content="page.page.content" @wikilink="openPage" />
    </el-drawer>

    <!-- 沉淀 -->
    <el-dialog v-model="saveOpen" title="沉淀为 SYNTHESIS 综论页" width="480px">
      <el-input v-model="saveTitle" placeholder="页面标题，如：知识编译 vs RAG（问答沉淀）" />
      <template #footer>
        <el-button @click="saveOpen = false">取消</el-button>
        <el-button type="primary" @click="fileback">确认沉淀</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../api.js'
import MarkdownView from '../components/MarkdownView.vue'

const question = ref('')
const busy = ref(false)
const resp = ref(null)
const history = ref([])
const drawer = ref(false)
const page = ref(null)
const saveOpen = ref(false)
const saveTitle = ref('')

async function ask() {
  if (!question.value.trim() || busy.value) return
  busy.value = true
  resp.value = null
  try {
    const r = await api('/api/query', { method: 'POST', json: { question: question.value } })
    if (r.code !== 0) { ElMessage.error(r.message); return }
    resp.value = r.data
    saveTitle.value = question.value.slice(0, 20) + '（问答沉淀）'
    loadHistory()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    busy.value = false
  }
}

async function openPage(title) {
  // 标题 → 页面：先查列表找 id
  const list = await api('/api/pages')
  const hit = (list.data || []).find(p => p.title === title)
  if (!hit) { ElMessage.warning('页面不存在（可能是死链）'); return }
  const r = await api('/api/pages/' + hit.id)
  page.value = r.data
  drawer.value = true
}

async function fileback() {
  const r = await api('/api/query/fileback', {
    method: 'POST',
    json: { question: question.value, answer: resp.value.answer, title: saveTitle.value }
  })
  if (r.code === 0) {
    ElMessage.success('已沉淀为综论页（知识库 +1）')
    saveOpen.value = false
  } else {
    ElMessage.error(r.message)
  }
}

async function loadHistory() {
  const r = await api('/api/query/history')
  history.value = r.data || []
}

onMounted(loadHistory)
</script>
