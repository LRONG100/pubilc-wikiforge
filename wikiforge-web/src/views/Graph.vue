<template>
  <el-card>
    <template #header>
      <b>知识图谱（双链可视化）</b>
      <el-button size="small" style="float:right" @click="draw">刷新</el-button>
    </template>
    <div ref="box" style="width:100%;height:640px"></div>
    <div style="margin-top:8px;font-size:12px;color:#888">
      节点颜色：<el-tag size="small">SOURCE</el-tag>
      <el-tag size="small" type="warning">ENTITY</el-tag>
      <el-tag size="small" type="success">CONCEPT</el-tag>
      <el-tag size="small" type="danger">SYNTHESIS</el-tag>
      —— 拖拽整理布局，<b>点击节点看内容</b>
    </div>

    <!-- 点击节点 → 页面抽屉 -->
    <el-drawer v-model="drawer" size="50%" :title="page?.page?.title">
      <template v-if="page">
        <el-tag size="small">{{ page.page.type }}</el-tag>
        <el-tag size="small" type="info" style="margin-left:4px">v{{ page.page.version }}</el-tag>
        <div style="margin-top:12px">
          <MarkdownView :content="page.page.content" @wikilink="jumpTo" />
        </div>
        <el-divider />
        <div v-if="page.backlinks.length">
          <b>反链：</b>
          <el-tag v-for="b in page.backlinks" :key="b.fromId" style="margin:2px" type="warning">{{ titleOf(b.fromId) }}</el-tag>
        </div>
        <div v-if="page.outgoing.length">
          <b>出链：</b>
          <el-tag v-for="o in page.outgoing" :key="o.toTitle" type="success"
                  style="margin:2px;cursor:pointer" @click="jumpTo(o.toTitle)">{{ o.toTitle }}</el-tag>
        </div>
      </template>
    </el-drawer>
  </el-card>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import * as echarts from 'echarts'
import { ElMessage } from 'element-plus'
import { api } from '../api.js'
import MarkdownView from '../components/MarkdownView.vue'

const box = ref(null)
const drawer = ref(false)
const page = ref(null)
let chart = null
let nodes = []

const COLOR = { SOURCE: '#409eff', ENTITY: '#e6a23c', CONCEPT: '#67c23a', SYNTHESIS: '#f56c6c' }

function titleOf(id) {
  return nodes.find(n => n.id === String(id))?.name || '#' + id
}

function jumpTo(title) {
  const n = nodes.find(x => x.name === title)
  if (n) open(n.id)
}

async function open(id) {
  const r = await api('/api/pages/' + id)
  page.value = r.data
  drawer.value = true
}

async function draw() {
  const r = await api('/api/graph')
  const g = r.data
  nodes = g.nodes.map(n => ({
    id: String(n.id), name: n.title, symbolSize: 26,
    itemStyle: { color: COLOR[n.type] || '#909399' },
    category: n.type
  }))
  const edges = g.edges.map(e => {
    const target = g.nodes.find(n => n.title === e.targetTitle)
    return target ? { source: String(e.source), target: String(target.id) } : null
  }).filter(Boolean)
  chart.setOption({
    tooltip: {},
    legend: [{ data: ['SOURCE', 'ENTITY', 'CONCEPT', 'SYNTHESIS'] }],
    series: [{
      type: 'graph', layout: 'force', roam: true, draggable: true,
      force: { repulsion: 320, edgeLength: 120 },
      label: { show: true, fontSize: 11 },
      data: nodes, links: edges,
      categories: ['SOURCE', 'ENTITY', 'CONCEPT', 'SYNTHESIS'].map(c => ({ name: c }))
    }]
  })
}

onMounted(() => {
  chart = echarts.init(box.value)
  chart.on('click', (params) => {
    if (params.dataType === 'node') open(params.data.id)
  })
  draw()
})
</script>
