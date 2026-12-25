/**
 * 页面事件分发器：把 schema.events 按 trigger / targetKey 挂载到渲染页。
 *
 * 安全约束（与后端对齐）：
 *   - 条件 DSL 只做受限字段比较（eq/ne/gt/gte/lt/lte/contains/in + and/or），不 eval、不执行函数；
 *   - 字段白名单由调用方传入（当前页 fieldKey/vModel 及上下文键），白名单外字段判 false；
 *   - 条件节点/规则缺失、无合法运算符、未知 and/or 组合符一律失败关闭（返回 false 不触发）；
 *   - 内联 type 白名单由后端 limits.inlineTypes 下发（默认 HTTP / INTERNAL 兜底，COMMAND 后端强拒绝）；
 *   - beforeSubmit 失败关闭：显式 blocked=true、非成功响应或执行异常均阻断并汇总原因；其余触发器单事件失败记日志后继续。
 */
import { executeAction, executeInline } from '@/api/custompanel'
import { toParams } from '@/utils/generator/adapter'

/** 条件 DSL 支持的运算符 */
const OPS = ['eq', 'ne', 'gt', 'gte', 'lt', 'lte', 'contains', 'in']
/** 内联类型兜底白名单（优先使用后端 limits.inlineTypes 下发值） */
const INLINE_TYPE_FALLBACK = ['HTTP', 'INTERNAL']

/** 数值比较：双方均可转数值则按数值，否则按字符串 */
function compareValues(a, b) {
  const na = Number(a)
  const nb = Number(b)
  if (!isNaN(na) && !isNaN(nb) && a !== '' && b !== '') {
    return na === nb ? 0 : (na < nb ? -1 : 1)
  }
  const sa = String(a)
  const sb = String(b)
  return sa === sb ? 0 : (sa < sb ? -1 : 1)
}

function inlineTypeValues(list) {
  if (!Array.isArray(list) || !list.length) return INLINE_TYPE_FALLBACK
  const values = list.map(t => (typeof t === 'string' ? t : (t && t.value))).filter(Boolean)
  return values.length ? values : INLINE_TYPE_FALLBACK
}

function blockReason(response, fallback) {
  const data = response && response.data
  if (data && typeof data === 'object') {
    if (typeof data.reason === 'string' && data.reason.trim()) return data.reason.trim()
    if (typeof data.msg === 'string' && data.msg.trim()) return data.msg.trim()
    if (typeof data.message === 'string' && data.message.trim()) return data.message.trim()
  }
  if (response && typeof response.msg === 'string' && response.msg.trim()
      && response.msg.indexOf('HTTP 调用成功') < 0 && response.msg.indexOf('动作已执行') !== 0) {
    return response.msg.trim()
  }
  return fallback || '提交被事件阻断'
}

function errorReason(err) {
  if (err && typeof err === 'object' && typeof err.message === 'string' && err.message.trim()) {
    return err.message.trim()
  }
  if (typeof err === 'string' && err && err !== 'error') return err
  return '提交前事件执行未成功（接口返回非成功状态或网络异常）'
}

/** 单条规则求值（同一规则上的多个运算符按 AND 全部成立才算通过；无运算符判 false） */
function evalRule(rule, ctx, allowedFields, depth) {
  if (!rule || typeof rule !== 'object' || Array.isArray(rule) || depth > 5) return false
  const field = rule.field
  if (typeof field !== 'string' || !field) return false
  // 字段白名单：未传（undefined/null）时不限制（兼容纯前端预览）；传入数组（含空数组）时严格拒绝越权字段
  if (allowedFields != null && (!Array.isArray(allowedFields) || allowedFields.indexOf(field) < 0)) return false
  const actual = ctx ? ctx[field] : undefined
  let matched = false
  for (let i = 0; i < OPS.length; i++) {
    const op = OPS[i]
    if (!(op in rule)) continue
    matched = true
    const expected = rule[op]
    let ok = false
    switch (op) {
      case 'eq': ok = String(actual) === String(expected); break
      case 'ne': ok = String(actual) !== String(expected); break
      case 'gt': ok = compareValues(actual, expected) > 0; break
      case 'gte': ok = compareValues(actual, expected) >= 0; break
      case 'lt': ok = compareValues(actual, expected) < 0; break
      case 'lte': ok = compareValues(actual, expected) <= 0; break
      case 'contains': ok = String(actual === undefined || actual === null ? '' : actual).indexOf(String(expected)) >= 0; break
      case 'in': ok = Array.isArray(expected) && expected.some(v => String(v) === String(actual)); break
      default: ok = false
    }
    if (!ok) return false
  }
  return matched
}

/** 条件表达式求值（and/or 可嵌套，深度上限 5，单节点规则上限 50；未配置条件恒真，非法条件失败关闭） */
export function evalCondition(conditionJson, ctx, allowedFields) {
  if (!conditionJson || (typeof conditionJson === 'string' && !conditionJson.trim())) return true
  let cond
  try {
    cond = typeof conditionJson === 'string' ? JSON.parse(conditionJson) : conditionJson
  } catch (e) {
    return false // 脏 JSON 安全失败：条件不成立，不触发事件
  }
  if (!cond || typeof cond !== 'object' || Array.isArray(cond)) return false
  return evalNode(cond, ctx, allowedFields, 0)
}

function evalNode(node, ctx, allowedFields, depth) {
  if (!node || typeof node !== 'object' || Array.isArray(node) || depth > 5) return false
  // 兼容单条规则（顶层直接是 {field, eq:...}）
  if (!Array.isArray(node.rules)) return evalRule(node, ctx, allowedFields, depth)
  const rules = node.rules.slice(0, 50)
  if (!rules.length) return false
  const op = String(node.op || 'and').toLowerCase()
  if (op !== 'and' && op !== 'or') return false
  const results = rules.map(r => {
    if (r && (r.op || Array.isArray(r.rules))) return evalNode(r, ctx, allowedFields, depth + 1)
    return evalRule(r, ctx, allowedFields, depth + 1)
  })
  return op === 'or' ? results.some(Boolean) : results.every(Boolean)
}

/**
 * 按 trigger + targetKey 取启用事件，按 priority 升序。
 * targetKey 非空时命中该组件绑定事件及页面级（targetKey 留空）事件；targetKey 为空（页面级触发）时命中该 trigger 全部事件。
 */
export function pickEvents(events, trigger, targetKey) {
  if (!Array.isArray(events)) return []
  return events
    .filter(e => e && e.enabled !== '0' && e.trigger === trigger &&
      (!targetKey || e.targetKey === targetKey || !e.targetKey))
    .slice()
    .sort((a, b) => (Number(a.priority) || 0) - (Number(b.priority) || 0))
}

/**
 * 触发事件（异步）：内联优先，否则走绑定 action。
 * options: { events, allowedFields, inlineTypes, pageId, recordId }
 * @returns Promise<{ blocked: boolean, reasons: string[], results: Array }>
 */
export async function fireEvent(trigger, targetKey, ctx, options) {
  const opts = options || {}
  const chosen = pickEvents(opts.events, trigger, targetKey)
  const allowedInline = inlineTypeValues(opts.inlineTypes)
  const results = []
  const reasons = []
  const isBefore = trigger === 'beforeSubmit'
  for (let i = 0; i < chosen.length; i++) {
    const e = chosen[i]
    if (!evalCondition(e.conditionJson, ctx, opts.allowedFields)) continue
    const params = toParams(ctx)
    const payloadBase = {
      params,
      pageId: opts.pageId != null ? opts.pageId : (ctx && ctx.pageId != null ? ctx.pageId : undefined),
      recordId: opts.recordId != null ? opts.recordId : (ctx && ctx.recordId != null ? ctx.recordId : undefined)
    }
    try {
      let response
      if (e.inlineType) {
        if (allowedInline.indexOf(e.inlineType) < 0) {
          throw new Error('内联类型不在允许范围（仅 ' + allowedInline.join(' / ') + '；后台命令请绑定动作）：' + e.inlineType)
        }
        if (!e.inlineTarget || !String(e.inlineTarget).trim()) {
          throw new Error('内联目标不能为空')
        }
        response = await executeInline(Object.assign({}, payloadBase, {
          type: e.inlineType,
          target: e.inlineTarget
        }))
      } else if (e.actionId != null && e.actionId !== '') {
        response = await executeAction(e.actionId, payloadBase)
      } else {
        throw new Error('事件未配置绑定动作或内联目标')
      }
      // 防御非 200 被直接 resolve（request.js 正常会对 code!==200 走 reject）
      if (response && response.code != null && Number(response.code) !== 200) {
        throw new Error(blockReason(response, '事件执行返回非成功状态'))
      }
      const data = response && response.data && typeof response.data === 'object' ? response.data : {}
      const blocked = (response && response.blocked === true) || data.blocked === true
      if (blocked) {
        const r = blockReason(response, '事件显式返回 blocked=true')
        if (reasons.indexOf(r) < 0) reasons.push(r)
      }
      results.push({ event: e, response, blocked })
    } catch (err) {
      // beforeSubmit 失败关闭：接口异常/非法配置均阻断提交；其余触发器失败不中断后续事件
      const reason = errorReason(err)
      if (isBefore && reasons.indexOf(reason) < 0) reasons.push(reason)
      console.warn('[CustomPanel] 事件执行失败' + (isBefore ? '（beforeSubmit 失败关闭，已阻断提交）' : '（已忽略继续）'), e.eventId || e.name, err)
      results.push({ event: e, error: err, blocked: isBefore })
    }
  }
  const blocked = isBefore && results.some(r => r.blocked === true)
  return { blocked, reasons, results }
}

