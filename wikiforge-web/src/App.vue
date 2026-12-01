<template>
  <el-container v-if="logged" style="min-height: 100vh">
    <el-header style="display:flex;align-items:center;gap:16px;background:#1f2d3d;color:#fff">
      <b>⚒ WikiForge 管理台</b>
      <el-menu mode="horizontal" :default-active="$route.path" router
               style="flex:1;background:transparent;border:none" text-color="#fff" active-text-color="#ffd04b">
        <el-menu-item index="/ask">💬 问答</el-menu-item>
        <el-menu-item index="/ingest">喂料</el-menu-item>
        <el-menu-item index="/tasks">编译任务</el-menu-item>
        <el-menu-item index="/pages">知识库</el-menu-item>
        <el-menu-item index="/graph">图谱</el-menu-item>
      </el-menu>
      <span>{{ user }} <el-button size="small" @click="logout">退出</el-button></span>
    </el-header>
    <el-main><router-view /></el-main>
  </el-container>
  <router-view v-else />
</template>

<script setup>
import { computed } from 'vue'
const logged = computed(() => !!localStorage.getItem('wf_token'))
const user = localStorage.getItem('wf_user') || ''
function logout() {
  localStorage.removeItem('wf_token')
  localStorage.removeItem('wf_roles')
  location.hash = '#/login'
}
</script>
