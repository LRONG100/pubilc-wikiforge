<template>
  <div style="display:flex;justify-content:center;align-items:center;min-height:100vh;background:#f0f2f5">
    <el-card style="width:360px">
      <h3 style="text-align:center">⚒ WikiForge 管理台</h3>
      <el-form @submit.prevent="login">
        <el-form-item label="账号"><el-input v-model="username" /></el-form-item>
        <el-form-item label="口令"><el-input v-model="password" type="password" show-password /></el-form-item>
        <el-button type="primary" native-type="submit" style="width:100%">登录</el-button>
      </el-form>
      <el-alert v-if="err" :title="err" type="error" style="margin-top:12px" />
      <div style="margin-top:12px;font-size:12px;color:#888">
        演示账号：admin/admin123（全部）· reviewer/review123（审核）· contributor/contrib123（喂料）· reader/read123（只读）
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { api } from '../api.js'

const username = ref('admin')
const password = ref('admin123')
const err = ref('')

async function login() {
  err.value = ''
  try {
    const r = await api('/api/auth/login', { method: 'POST', json: { username: username.value, password: password.value } })
    if (r.code !== 0) { err.value = r.message; return }
    localStorage.setItem('wf_token', r.data.token)
    localStorage.setItem('wf_user', r.data.username)
    localStorage.setItem('wf_roles', JSON.stringify(r.data.roles))
    location.hash = '#/ingest'
    location.reload()
  } catch (e) {
    err.value = '登录失败：' + e.message
  }
}
</script>
