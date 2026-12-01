<template>
  <!-- 高度锁死到视口内：左右两栏各自独立滚动，互不牵连 -->
  <el-container style="height: calc(100vh - 100px)">
    <el-aside width="320px" style="overflow-y: auto">
      <el-card style="margin-right:12px">
        <el-input v-model="q" placeholder="过滤标题..." clearable style="margin-bottom:8px" />
        <el-menu @select="(idx) => open(idx)">
          <el-sub-menu v-for="group in grouped" :key="group.type" :index="group.type">
            <template #title>{{ group.type }}（{{ group.items.length }}）</template>
            <el-menu-item v-for="p in group.items" :key="p.id" :index="String(p.id)">
              {{ p.title }}
            </el-menu-item>
          </el-sub-menu>
        </el-menu>
      </el-card>
    </el-aside>
    <el-main style="overflow-y: auto">
      <el-card v-if="page">
        <template #header>
          <el-button v-if="backStack.length" size="small" @click="goBack" style="margin-right:8px">← 返回</el-button>
          <b>{{ page.page.title }}</b>
          <el-tag size="small" style="margin-left:8px">{{ page.page.type }}</el-tag>
          <el-tag size="small" type="info" style="margin-left:4px">v{{ page.page.version }}</el-tag>
          <span style="float:right">
            <el-button size="small" @click="startEdit">{{ editing ? '取消' : '编辑' }}</el-button>
            <el-button size="small" type="warning" @click="rollbackOpen = true">回滚</el-button>
            <el-button size="small" type="danger" @click="remove">删除</el-button>
          </span>
        </template>
        <!-- 编辑模式 -->
        <template v-if="editing">
          <el-input v-model="editContent" type="textarea" :rows="18" />
          <el-button type="primary" style="margin-top:8px" @click="saveEdit">保存（生成新版本）</el-button>
        </template>
        <MarkdownView v-else :content="page.page.content" @wikilink="openByTitle" />
        <el-divider />
        <div v-if="page.backlinks.length">
          <b>反链（谁引用了它）：</b>
          <el-tag v-for="b in page.backlinks" :key="b.fromId" type="warning" style="margin:2px">{{ titleOf(b.fromId) }}</el-tag>
        </div>
        <div v-if="page.outgoing.length">
          <b>出链（它引用了谁）：</b>
          <el-tag v-for="o in page.outgoing" :key="o.toTitle" type="success" style="margin:2px">{{ o.toTitle }}</el-tag>
        </div>
      </el-card>
      <el-empty v-else description="从左侧选择一个页面" />
    </el-main>

    <!-- 回滚对话框 -->
    <el-dialog v-model="rollbackOpen" title="回滚到历史版本（生成新版本，历史不删）" width="420px">
      <el-select v-model="rollbackTo" style="width:100%">
        <el-option v-for="v in (page?.versions || [])" :key="v.version"
                   :label="`v${v.version} · ${v.opBy} · ${v.createdAt?.slice(0, 10)}`"
                   :value="v.version" />
      </el-select>
      <template #footer>
        <el-button @click="rollbackOpen = false">取消</el-button>
        <el-button type="warning" @click="rollback">回滚</el-button>
      </template>
    </el-dialog>
  </el-container>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api, canReview } from '../api.js'
import MarkdownView from '../components/MarkdownView.vue'

const pages = ref([])
const q = ref('')
const page = ref(null)
const editing = ref(false)
const editContent = ref('')
const rollbackOpen = ref(false)
const rollbackTo = ref(1)
const backStack = ref([]) // 阅读历史：双链/侧栏跳转时压栈，支持返回

const grouped = computed(() => {
  const map = {}
  for (const p of pages.value) {
    if (q.value && !p.title.includes(q.value)) continue
    ;(map[p.type] ||= []).push(p)
  }
  return Object.entries(map).map(([type, items]) => ({ type, items }))
})

function titleOf(id) {
  return pages.value.find(p => String(p.id) === String(id))?.title || '#' + id
}

/** 双链点击：按标题跳页（找不到 = 死链，提示而不是跳空） */
async function openByTitle(title) {
  const hit = pages.value.find(p => p.title === title)
  if (hit) {
    await open(hit.id)
  } else {
    ElMessage.warning(`「${title}」还没有对应的页面（死链，lint 会跟进）`)
  }
}

async function open(id, fromBack = false) {
  if (!fromBack && page.value && String(page.value.page.id) !== String(id)) {
    backStack.value.push(page.value.page.id)
  }
  const r = await api('/api/pages/' + id)
  page.value = r.data
  editing.value = false
}

async function goBack() {
  const prev = backStack.value.pop()
  if (prev != null) {
    await open(prev, true)
  }
}

function startEdit() {
  if (!canReview()) { ElMessage.warning('编辑需要 REVIEWER 角色'); return }
  editContent.value = page.value.page.content
  editing.value = !editing.value
}

async function saveEdit() {
  const r = await api('/api/pages/' + page.value.page.id, {
    method: 'PUT',
    json: { content: editContent.value, expectedVersion: page.value.page.version, opBy: 'manual-edit' }
  })
  if (r.code !== 0) { ElMessage.error(r.message); return }
  ElMessage.success('已保存（v' + r.data.page.version + '）')
  page.value = r.data
  editing.value = false
}

async function rollback() {
  const r = await api('/api/pages/' + page.value.page.id + '/rollback', {
    method: 'POST', json: { toVersion: rollbackTo.value }
  })
  if (r.code !== 0) { ElMessage.error(r.message); return }
  ElMessage.success('已回滚到 v' + rollbackTo.value + '（生成新版本 v' + r.data.page.version + '）')
  page.value = r.data
  rollbackOpen.value = false
}

async function remove() {
  if (!canReview()) { ElMessage.warning('删除需要 REVIEWER 角色'); return }
  try {
    await ElMessageBox.confirm(
      `删除「${page.value.page.title}」？文件将移入 .trash/ 回收站（可反悔），双链会留下死链（lint 会提醒）。`,
      '确认删除', { type: 'warning' })
  } catch { return }
  const r = await api('/api/pages/' + page.value.page.id, { method: 'DELETE' })
  if (r.code !== 0) { ElMessage.error(r.message); return }
  ElMessage.success('已删除：' + r.data + '（回收站可找回）')
  page.value = null
  const list = await api('/api/pages')
  pages.value = list.data || []
}

onMounted(async () => {
  const r = await api('/api/pages')
  pages.value = r.data || []
})
</script>
