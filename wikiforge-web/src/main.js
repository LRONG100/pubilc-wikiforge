import { createApp } from 'vue'
import { createRouter, createWebHashHistory } from 'vue-router'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import App from './App.vue'
import Login from './views/Login.vue'
import Ingest from './views/Ingest.vue'
import Tasks from './views/Tasks.vue'
import Pages from './views/Pages.vue'
import Graph from './views/Graph.vue'
import Ask from './views/Ask.vue'

const router = createRouter({
  history: createWebHashHistory(),
  routes: [
    { path: '/login', component: Login },
    { path: '/ask', component: Ask },
    { path: '/ingest', component: Ingest },
    { path: '/tasks', component: Tasks },
    { path: '/pages', component: Pages },
    { path: '/graph', component: Graph },
    { path: '/', redirect: '/ask' }
  ]
})

// 路由守卫：没有 token 一律去登录
router.beforeEach((to) => {
  if (to.path !== '/login' && !localStorage.getItem('wf_token')) {
    return '/login'
  }
})

createApp(App).use(router).use(ElementPlus).mount('#app')
