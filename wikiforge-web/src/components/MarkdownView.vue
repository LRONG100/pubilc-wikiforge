<template>
  <div class="md-body" @click="onClick">
    <div v-html="html"></div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import MarkdownIt from 'markdown-it'
import DOMPurify from 'dompurify'

/**
 * Markdown 渲染组件（全站知识阅读统一用它）：
 * - markdown-it 渲染 + DOMPurify 消毒（内容可能含原始 HTML，必须清洗）
 * - 内置 [[双链]] 插件：渲染为可点击链接，点击 emit('wikilink', 页面名) 由父组件跳页
 */
const props = defineProps({ content: { type: String, default: '' } })
const emit = defineEmits(['wikilink'])

const md = new MarkdownIt({ html: true, linkify: true, breaks: false })

// [[双链]] 行内规则：[[目标]] 或 [[目标|别名]]
md.inline.ruler.before('link', 'wikilink', (state, silent) => {
  const src = state.src
  const pos = state.pos
  if (src.charCodeAt(pos) !== 0x5B || src.charCodeAt(pos + 1) !== 0x5B) return false
  const end = src.indexOf(']]', pos + 2)
  if (end < 0) return false
  const inner = src.slice(pos + 2, end)
  const pipe = inner.indexOf('|')
  const target = (pipe >= 0 ? inner.slice(0, pipe) : inner).trim()
  const label = (pipe >= 0 ? inner.slice(pipe + 1) : inner).trim()
  if (!target) return false
  if (!silent) {
    const token = state.push('wikilink', '', 0)
    token.content = target
    token.meta = { label: label || target }
  }
  state.pos = end + 2
  return true
})

md.renderer.rules.wikilink = (tokens, idx) => {
  const t = tokens[idx]
  const target = md.utils.escapeHtml(t.content)
  const label = md.utils.escapeHtml(t.meta.label || t.content)
  return `<a href="javascript:void(0)" class="wikilink" data-title="${target}">${label}</a>`
}

const html = computed(() =>
  DOMPurify.sanitize(md.render(props.content || ''), {
    ADD_ATTR: ['data-title', 'target', 'rel']
  })
)

function onClick(e) {
  const a = e.target.closest && e.target.closest('.wikilink')
  if (a) emit('wikilink', a.dataset.title)
}
</script>

<style>
.md-body {
  line-height: 1.85;
  font-size: 14px;
  color: #1f2329;
  word-break: break-word;
}
.md-body h1 { font-size: 22px; margin: 4px 0 12px; padding-bottom: 8px; border-bottom: 1px solid #e4e7ed; }
.md-body h2 { font-size: 18px; margin: 18px 0 10px; padding-bottom: 6px; border-bottom: 1px solid #f0f2f5; }
.md-body h3 { font-size: 16px; margin: 14px 0 8px; }
.md-body p { margin: 8px 0; }
.md-body ul, .md-body ol { padding-left: 22px; margin: 8px 0; }
.md-body li { margin: 4px 0; }
.md-body blockquote {
  margin: 10px 0; padding: 6px 12px;
  border-left: 3px solid #e6a23c; background: #fdf6ec; color: #6b5b3e;
}
.md-body code {
  background: #f4f4f5; padding: 1px 6px; border-radius: 4px;
  font-family: Consolas, monospace; font-size: 13px;
}
.md-body pre {
  background: #1f2d3d; color: #e6e6e6; padding: 12px;
  border-radius: 6px; overflow: auto; font-size: 13px;
}
.md-body pre code { background: transparent; padding: 0; color: inherit; }
.md-body table { border-collapse: collapse; margin: 10px 0; }
.md-body th, .md-body td { border: 1px solid #dcdfe6; padding: 6px 10px; }
.md-body th { background: #f5f7fa; }
.md-body hr { border: none; border-top: 1px solid #e4e7ed; margin: 16px 0; }
.md-body a:not(.wikilink) { color: #409eff; }
.wikilink {
  color: #409eff; cursor: pointer;
  border-bottom: 1px dashed #a0cfff; text-decoration: none;
}
.wikilink:hover { color: #66b1ff; }
</style>
