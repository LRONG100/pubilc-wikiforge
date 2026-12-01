<template>
  <el-card>
    <template #header><b>喂料：上传 / 粘贴资料 → 编译进知识库</b></template>
    <el-tabs>
      <el-tab-pane label="上传文件（支持多选）">
        <el-upload drag multiple :auto-upload="false" :on-change="addFile" :on-remove="removeFile"
                   :limit="20" accept=".md,.txt,.pdf,.docx,.html,.htm,.png,.jpg,.jpeg">
          <div style="padding:20px">
            拖拽或<b>一次选择多个文件</b>（md/txt/pdf/docx/html/截图，最多 20 个）<br/>
            <span style="font-size:12px;color:#888">拆分的大 PDF 按章节分次喂效果最好</span>
          </div>
        </el-upload>
        <el-button type="primary" :disabled="!files.length || busy" style="margin-top:8px" @click="uploadAll">
          {{ busy ? `提交中 ${done}/${files.length}…` : `提交编译（${files.length} 个文件）` }}
        </el-button>
      </el-tab-pane>
      <el-tab-pane label="粘贴文本">
        <el-input v-model="title" placeholder="资料标题" style="margin-bottom:8px" />
        <el-input v-model="content" type="textarea" :rows="10" placeholder="粘贴内容（markdown）" />
        <el-button type="primary" :disabled="!title || !content || busy" style="margin-top:8px" @click="submitText">提交编译</el-button>
      </el-tab-pane>
    </el-tabs>

    <!-- 批量结果清单 -->
    <div v-if="results.length" style="margin-top:12px">
      <el-table :data="results" size="small">
        <el-table-column prop="name" label="文件" />
        <el-table-column label="结果" width="260">
          <template #default="{ row }">
            <el-tag v-if="row.ok" :type="row.reused ? 'info' : 'success'" size="small">
              {{ row.reused ? '重复资料·零成本' : '已入队' }} #{{ row.taskId }}
            </el-tag>
            <el-tag v-else type="danger" size="small">{{ row.error }}</el-tag>
          </template>
        </el-table-column>
      </el-table>
      <router-link to="/tasks" style="font-size:12px">→ 去任务页看编译进度/确认发布</router-link>
    </div>
    <el-alert v-if="msg" :title="msg" type="success" style="margin-top:12px" />
    <el-alert v-if="err" :title="err" type="error" style="margin-top:12px" />
  </el-card>
</template>

<script setup>
import { ref } from 'vue'
import { api } from '../api.js'

const files = ref([])
const title = ref('')
const content = ref('')
const busy = ref(false)
const done = ref(0)
const results = ref([])
const msg = ref('')
const err = ref('')

function addFile(f) {
  if (f.raw && !files.value.some(x => x.uid === f.uid)) files.value.push({ uid: f.uid, raw: f.raw, name: f.name })
}
function removeFile(f) {
  files.value = files.value.filter(x => x.uid !== f.uid)
}

async function uploadAll() {
  busy.value = true
  err.value = ''
  results.value = []
  done.value = 0
  const queue = [...files.value]
  // 逐个提交：每个文件独立入队编译（顺序提交，避免瞬间打爆 API）
  for (const f of queue) {
    try {
      const form = new FormData()
      form.append('file', f.raw)
      const r = await api('/api/ingest', { method: 'POST', body: form })
      results.value.push(r.code === 0
        ? { name: f.name, ok: true, taskId: r.data.taskId, reused: r.data.reused }
        : { name: f.name, ok: false, error: r.message })
    } catch (e) {
      results.value.push({ name: f.name, ok: false, error: e.message })
    }
    done.value++
  }
  const okCount = results.value.filter(x => x.ok).length
  msg.value = `${okCount}/${queue.length} 个文件已入队编译（秒回，编译在后台跑）`
  files.value = []
  busy.value = false
}

async function submitText() {
  busy.value = true; err.value = ''; msg.value = ''
  try {
    const r = await api('/api/ingest/text', { method: 'POST', json: { title: title.value, content: content.value } })
    if (r.code !== 0) { err.value = r.message; return }
    msg.value = `已入队编译：任务 #${r.data.taskId}（状态 ${r.data.status}）`
  } catch (e) { err.value = e.message } finally { busy.value = false }
}
</script>
