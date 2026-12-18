/**
 * SOYS 平台契约消费封装（@soys 契约 v6 · 严格消费 · SOYSHTTPOverMC 1.5.0+）。
 *
 * 契约文件 public/__SOYS_CONTEXT__.js 由 SOYS ContractInjector 按 owner 插件注入后下发，
 * 子应用只是接收方：这里【只读取】window.SOYS_CONTEXT 的既有字段，
 * 不新增任何全局命名、不改写契约文件、不提供任何兜底值。
 * 契约缺失或字段残缺一律视为部署错误并直接抛错，避免静默落到错误的 API / 页面命名空间。
 *
 * 契约原语（SoysContextContractVO，SOYS v1.5.0）：
 *   scheme / host / port / apiPrefix / pluginsPrefix / apiFullPrefix / pageFullPrefix
 *   / webResourcePrefix / pageBase / spaFallback / fpEnabled / fpStrict
 *   / erpModuleId / erpModuleRoot
 *
 * v6（SOYS 1.5.0 起）：
 *   - ERP 模块标识与模块路由根改为【直接消费契约字段】，不再由 pluginsPrefix 末段拼 "-ERP" 反推：
 *       erpModuleId   ← 契约，值 = McerpExpansion#getIdentifier()（本项目为 CustomPanel-ERP）
 *       erpModuleRoot ← 契约，值 = "/" + NameSafe.path(identifier)（/custompanelerp），
 *                       与 MCERP MenuRouteServiceImpl 合成 RouterVO 模块 path 同源。
 *     反推在 identifier 与插件名不同值时必然错位（契约字段的引入原因），故 v6 删除反推逻辑。
 *   - 移除 v5 的 moduleKey 派生（无任何消费方，且与契约 erpModuleRoot 重复）。
 *
 * 本项目（CustomPanel）与模板的差异：
 *   子应用【页面路由根】仍由 PanelExpansion.pageDirRoot() 决定为 custompanel-erp（保留横线），
 *   它属于页面 URL 段（/web/plugins/CustomPanel/custompanel-erp/...），契约未提供该字段，
 *   故 moduleRoot 仍为本地常量；而 MCERP 模块路由根走 identifier（/custompanelerp）。
 *   两者永远不同源，故这里分别暴露：
 *     moduleMatchPath → 契约 erpModuleRoot（/custompanelerp），用于裁剪菜单树；
 *     moduleRoot      → 本地 vue-router 路由根（/custompanel-erp），用于路由注册与页面跳转。
 */
const ctx = typeof window !== 'undefined' ? window.SOYS_CONTEXT : null

if (!ctx) {
  throw new Error('[SOYS] 契约未注入：必须由托管层注入 __SOYS_CONTEXT__.js 后再加载本应用')
}

// 本应用运行所需的契约字段，缺一则视为契约版本不匹配 / 注入异常（不做静默兜底）。
// erpModuleId / erpModuleRoot 自 SOYS 1.5.0 起注入（由 MCERP McerpExpansion#contractFields 声明），
// 缺失即说明服务端 SOYS 或 MCERP 低于 1.5.0，此时模块标识无从得知，宁可抛错也不猜测。
const REQUIRED_FIELDS = [
  'scheme', 'host', 'port', 'apiPrefix', 'pluginsPrefix', 'apiFullPrefix',
  'pageFullPrefix', 'pageBase', 'webResourcePrefix', 'spaFallback',
  'erpModuleId', 'erpModuleRoot'
]
const missing = REQUIRED_FIELDS.filter(k => ctx[k] === undefined || ctx[k] === null || ctx[k] === '')
if (missing.length) {
  throw new Error('[SOYS] 契约字段缺失：' + missing.join(', ')
    + '（erpModuleId / erpModuleRoot 需 SOYSHTTPOverMC ≥ 1.5.0 且 MCERP ≥ 1.5.0）')
}

// owner 插件标识 = pluginsPrefix 的末段（/plugins/CustomPanel → CustomPanel）。
// 仅用于日志/调试可读性，模块标识一律取契约 erpModuleId，不再参与任何推导。
const segments = ctx.pluginsPrefix.split('/').filter(Boolean)
const ownerPlugin = segments[segments.length - 1]
if (!ownerPlugin) {
  throw new Error('[SOYS] 契约 pluginsPrefix 无法派生插件标识：' + ctx.pluginsPrefix)
}

/** ERP 模块标识（契约注入，= McerpExpansion#getIdentifier()）：CustomPanel-ERP */
const moduleId = ctx.erpModuleId

/** 模块路由根（契约注入，= "/" + NameSafe.path(identifier)）：/custompanelerp */
const moduleMatchPath = ctx.erpModuleRoot

/**
 * 子应用路由根：必须与 PanelExpansion.pageDirRoot() 的目录段一致（custompanel-erp，保留横线）。
 * 它是页面 URL 段，契约未提供该字段，与 MCERP 的模块路由名永远不同源，故单独声明；
 * menuAdapter 负责把后端模块 path 映射到该根，见 router/menuAdapter.js。
 */
const moduleRoot = '/custompanel-erp'

const apiBaseURL = ctx.apiFullPrefix
const pagePrefix = ctx.pageFullPrefix

const soysContext = {
  version: 6,
  server: ctx,                    // 服务器环境原语（只读）
  injected: true,
  apiPrefix: ctx.apiPrefix,
  pluginsPrefix: ctx.pluginsPrefix,
  pagePrefix,                     // 契约 pageFullPrefix
  pageBase: ctx.pageBase,         // vue-router base（附属插件 = pageFullPrefix + "/"）
  apiBaseURL,                     // axios baseURL / 上传 action / 头像回显统一使用
  moduleId,                       // ERP 模块标识（契约 erpModuleId = CustomPanel-ERP）
  moduleRoot,                     // 本地路由根（= PanelExpansion.pageDirRoot() 目录段）
  moduleMatchPath,                // 后端模块 path（契约 erpModuleRoot = /custompanelerp）
  loginUrl: '/login.html',
  capabilities: {
    spaFallback: ctx.spaFallback  // true → history；false → hash
  },

  /** 识别服务器提供的完整后端地址（基于注入原语运行时组装） */
  resolveServer() {
    const origin = ctx.scheme + '://' + ctx.host + (ctx.port && ctx.port !== 80 ? ':' + ctx.port : '')
    return {
      origin,
      scheme: ctx.scheme,
      host: ctx.host,
      port: ctx.port,
      backendBase: origin + apiBaseURL,
      loginUrl: origin + soysContext.loginUrl
    }
  }
}

// 暴露到全局便于浏览器控制台核对注入结果：window.SOYS_CONTEXT_API（既有调试通道，不新增命名）
if (typeof window !== 'undefined') {
  window.SOYS_CONTEXT_API = soysContext
}

export default soysContext
