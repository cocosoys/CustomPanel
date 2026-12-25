/**
 * RuoYi generator conf ↔ 本插件表单模型适配层。
 *
 * 后端 panel_layout.fieldsJson 是控件数组（每项含 tag / vModel / label / defaultValue…），
 * render.js 按 props:['conf'] 直接渲染 Element 控件。本模块负责：
 *   1) 解析布局 JSON、拍平遗留容器（children）并剔除设计器专用元数据；
 *   2) conf → formData 默认值（按 tag 归类型；el-button 不属于表单数据）；
 *   3) formData → 提交数据（键 = vModel，含空字符串与 false 以支持清空修改）；
 *   4) conf → el-form-item rules（required / regList.pattern，trigger 按组件类型映射）。
 */

import { trigger as TAG_TRIGGERS } from './config'

/** 设计器内部字段：不参与 Element 控件渲染 */
export const DESIGNER_META = [
  '__uid', '__vModel__', '__config__', 'layout', 'layoutTree',
  'tagIcon', 'changeTag', 'document', 'showInList', 'sortOrder',
  'formId', 'key', 'noLabel', 'labelWidth', 'regList', 'required'
]

/** 需要数组初值的控件 */
const ARRAY_TAGS = ['el-checkbox-group', 'el-cascader', 'el-upload']

/** 需要数值初值的控件 */
const NUMBER_TAGS = ['el-input-number', 'el-rate', 'el-slider']

/**
 * 解析布局 JSON（容错：脏 JSON 返回 null，由调用方降级到旧字段渲染分支）。
 */
export function parseLayout(layout) {
  if (!layout) return null
  let formConf = {}
  let fields = []
  try {
    formConf = layout.formConfJson ? JSON.parse(layout.formConfJson) : {}
  } catch (e) {
    formConf = {}
  }
  try {
    const raw = layout.fieldsJson ? JSON.parse(layout.fieldsJson) : []
    fields = Array.isArray(raw) ? raw : []
  } catch (e) {
    fields = []
  }
  return { formConf, fields }
}

/**
 * 拍平字段列表：展开 rowFormItem 等无 tag 或行容器类型的 children 子项，返回带 tag 的叶子控件。
 * 设计器加载、运行态渲染/表单模型/规则生成、按钮事件绑定列表共用，保证口径一致。
 */
export function flattenFields(fields) {
  const out = []
  const walk = list => {
    if (!Array.isArray(list)) return
    list.forEach(f => {
      if (!f || typeof f !== 'object') return
      if (Array.isArray(f.children) && (!f.tag || f.layout === 'rowFormItem')) {
        walk(f.children)
        return
      }
      if (f.tag) out.push(f)
    })
  }
  walk(fields)
  return out
}

/** 是否属于业务表单数据控件（按钮有 vModel 仅作点击事件 targetKey，不进表单模型与提交数据） */
export function isDataField(f) {
  return !!(f && f.tag && f.tag !== 'el-button' && f.vModel)
}

/**
 * 过滤出可渲染控件（含按钮以便界面渲染点击；拍平遗留容器；剔除设计器元数据）。
 */
export function renderableFields(fields) {
  return flattenFields(fields).map(f => {
    const conf = {}
    Object.keys(f).forEach(key => {
      if (DESIGNER_META.indexOf(key) < 0) conf[key] = f[key]
    })
    // render.js 的 componentChild 直接对 options 调 forEach：缺字段必须补空数组，否则运行时抛错
    if (['el-select', 'el-radio-group', 'el-checkbox-group', 'el-cascader'].indexOf(conf.tag) >= 0
        && !Array.isArray(conf.options)) {
      conf.options = []
    }
    if (conf.span === undefined || conf.span === null || conf.span === '') conf.span = 24
    return conf
  })
}

/** 控件默认表单值（按 tag 归类型） */
export function defaultValueOf(field) {
  if (!field) return ''
  if (ARRAY_TAGS.indexOf(field.tag) >= 0) {
    return Array.isArray(field.defaultValue) ? field.defaultValue.slice() : []
  }
  if (NUMBER_TAGS.indexOf(field.tag) >= 0) {
    return (field.defaultValue === undefined || field.defaultValue === null || field.defaultValue === '')
      ? undefined : Number(field.defaultValue)
  }
  if (field.tag === 'el-switch') {
    return (field.defaultValue === undefined || field.defaultValue === null) ? false : field.defaultValue
  }
  if (field.defaultValue !== undefined && field.defaultValue !== null) return field.defaultValue
  return ''
}

/** conf 数组 → formData 初值（跳过按钮与无 vModel 控件） */
export function buildFormModel(fields) {
  const model = {}
  flattenFields(fields).forEach(f => {
    if (!isDataField(f)) return
    model[f.vModel] = defaultValueOf(f)
  })
  return model
}

/** 按控件类型把表单值归一为后端契约（字符串 / 数值 / 布尔 / 数组） */
export function normalizeValue(field, value) {
  if (!field) return value
  if (ARRAY_TAGS.indexOf(field.tag) >= 0) {
    return Array.isArray(value) ? value : (value === undefined || value === null || value === '' ? [] : [value])
  }
  if (NUMBER_TAGS.indexOf(field.tag) >= 0) {
    return (value === undefined || value === null || value === '') ? undefined : Number(value)
  }
  if (field.tag === 'el-switch') {
    if (field['active-value'] !== undefined && field['active-value'] !== true) {
      return value === field['active-value'] || String(value) === String(field['active-value'])
    }
    return value === true || value === 'true' || value === '1'
  }
  if (Array.isArray(value)) return value.join(',')
  return (value === undefined || value === null) ? '' : String(value)
}

/** formData → 提交数据（键 = vModel；保留 '' 与 false 以便清空字段，仅省略 undefined/null） */
export function toSubmitData(fields, formData) {
  const data = {}
  flattenFields(fields).forEach(f => {
    if (!isDataField(f)) return
    const value = normalizeValue(f, (formData || {})[f.vModel])
    if (value !== undefined && value !== null) data[f.vModel] = value
  })
  return data
}

/** conf → el-form rules（required + regList.pattern；trigger 按 config.trigger 映射，非法正则不阻断渲染） */
export function buildRules(fields) {
  const rules = {}
  flattenFields(fields).forEach(f => {
    if (!isDataField(f)) return
    const list = []
    const label = f.label || f.vModel
    const meta = findMeta(fields, f.vModel) || f
    const trig = TAG_TRIGGERS[f.tag] || 'blur'
    if (meta.required === true || meta.required === '1') {
      list.push({ required: true, message: label + '不能为空', trigger: trig })
    }
    const patterns = Array.isArray(meta.regList) ? meta.regList : []
    patterns.forEach(p => {
      if (!p) return
      const pattern = typeof p === 'string' ? p : p.pattern
      if (!pattern) return
      try {
        list.push({
          pattern: new RegExp(pattern),
          message: (typeof p === 'object' && p.message) ? p.message : label + '格式不正确',
          trigger: trig
        })
      } catch (e) {
        // 非法正则表达式跳过该条规则，不影响表单其它校验与渲染
      }
    })
    if (list.length) rules[f.vModel] = list
  })
  return rules
}

/** 从原始 fields（含嵌套容器拍平）找同名控件元数据（required / regList 在渲染 conf 中被剔除） */
function findMeta(fields, vModel) {
  const flat = flattenFields(fields)
  for (let i = 0; i < flat.length; i++) {
    if (flat[i] && flat[i].vModel === vModel) return flat[i]
  }
  return null
}

/** 插值：target 中 {key} ← ctx[key]；未命中保留原样（后端 execute 亦做同一插值） */
export function interpolate(target, ctx) {
  if (!target) return ''
  let out = String(target)
  const source = ctx || {}
  Object.keys(source).forEach(key => {
    if (key.charAt(0) === '_') return
    const placeholder = '{' + key + '}'
    if (out.indexOf(placeholder) >= 0) {
      const val = source[key]
      out = out.split(placeholder).join(val === undefined || val === null ? '' : String(val))
    }
  })
  return out
}

/** 上下文 → 后端 params（键值均字符串；剔除 _row 等内部键；对象/数组转 JSON 字符串） */
export function toParams(ctx) {
  const params = {}
  const source = ctx || {}
  Object.keys(source).forEach(key => {
    if (key.charAt(0) === '_') return
    const val = source[key]
    if (val === undefined || val === null) return
    if (typeof val === 'object') {
      try { params[key] = JSON.stringify(val) } catch (e) { /* 忽略循环引用 */ }
    } else {
      params[key] = String(val)
    }
  })
  return params
}
