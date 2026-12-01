// 统一 API 封装：自动带 JWT、401 踢回登录页
export async function api(path, options = {}) {
  const headers = options.headers || {}
  const token = localStorage.getItem('wf_token')
  if (token) headers['Authorization'] = 'Bearer ' + token
  if (options.json !== undefined) {
    headers['Content-Type'] = 'application/json; charset=utf-8'
    options = { ...options, body: JSON.stringify(options.json) }
    delete options.json
  }
  const resp = await fetch(path, { ...options, headers })
  if (resp.status === 401) {
    localStorage.removeItem('wf_token')
    location.hash = '#/login'
    throw new Error('未登录')
  }
  return resp.json()
}

export function roles() {
  return JSON.parse(localStorage.getItem('wf_roles') || '[]')
}

export function canReview() {
  return roles().some(r => r === 'REVIEWER' || r === 'ADMIN')
}
