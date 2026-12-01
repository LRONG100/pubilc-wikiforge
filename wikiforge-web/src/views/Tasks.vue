<template>
  <el-card>
    <template #header>
      <b>编译任务</b>
      <el-button size="small" style="float:right" @click="load">刷新</el-button>
    </template>
    <el-table :data="tasks" @row-click="show" highlight-current-row style="cursor:pointer">
      <el-table-column prop="taskId" label="ID" width="180" />
      <el-table-column prop="sourceName" label="来源" />
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <el-tag :type="statusType(row.status)">{{ row.status }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="totalTokens" label="tokens" width="100" />
      <el-table-column label="页数" width="70">
        <template #default="{ row }">{{ row.pages.length }}</template>
      </el-table-column>
      <el-table-column label="操作" width="90">
        <template #default="{ row }">
          <el-button v-if="row.status === 'DLQ' || row.status === 'FAILED'"
                     size="small" type="warning" @click.stop="retry(row)">重试</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-drawer v-model="drawer" size="55%" :title="'任务 #' + cur?.taskId">
      <template v-if="cur">
        <div v-if="cur.status === 'PLANNED'">
          <el-button type="success" :disabled="!canReview()" @click="act('confirm')">✓ 确认发布</el-button>
          <el-button type="danger" :disabled="!canReview()" @click="act('reject')">✗ 驳回</el-button>
          <el-tag v-if="!canReview()" type="info" style="margin-left:8px">需要 REVIEWER 角色</el-tag>
        </div>
        <h4>暂存页面（点击展开 diff）</h4>
        <el-collapse>
          <el-collapse-item v-for="p in cur.pages" :key="p.title" :title="`${p.action} | ${p.type} | ${p.title}`">
            <pre style="background:#f6f8fa;padding:8px;overflow:auto">{{ p.diff }}</pre>
          </el-collapse-item>
        </el-collapse>
        <h4>编译 trace（时间线）</h4>
        <pre style="background:#1f2d3d;color:#9fe89f;padding:12px;overflow:auto;font-size:12px">{{ cur.traceText || '（暂无）' }}</pre>
      </template>
    </el-drawer>
    <el-alert v-if="msg" :title="msg" type="success" style="margin-top:12px" />
  </el-card>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { api, canReview } from '../api.js'

const tasks = ref([])
const drawer = ref(false)
const cur = ref(null)
const msg = ref('')

function statusType(s) {
  return { PLANNED: 'warning', CONFIRMED: 'success', COMPILING: 'primary', SUBMITTED: 'info', DLQ: 'danger', REJECTED: 'info', FAILED: 'danger' }[s] || 'info'
}

async function load() {
  const r = await api('/api/ingest')
  tasks.value = r.data || []
}

function show(row) {
  cur.value = row
  drawer.value = true
}

async function retry(row) {
  const r = await api(`/api/ingest/${row.taskId}/retry`, { method: 'POST' })
  if (r.code !== 0) { ElMessage.error(r.message); return }
  ElMessage.success('已重新入队（断点续跑/幂等保护）')
  await load()
}

async function act(kind) {
  const r = await api(`/api/ingest/${cur.value.taskId}/${kind}`, { method: 'POST' })
  if (r.code !== 0) {
    // 不看响应码就报成功 = 假成功提示（曾误导过一次，教训收录 stage-7 讲解）
    msg.value = ''
    ElMessage.error('操作失败：' + r.message)
    return
  }
  msg.value = kind === 'confirm' ? '已确认发布！知识库已更新' : '已驳回'
  drawer.value = false
  await load()
}

onMounted(load)
</script>
