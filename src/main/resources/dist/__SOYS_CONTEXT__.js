// SOYS ContractInjector 自动契约文件（@soys 契约 v6，SOYSHTTPOverMC ≥ 1.5.0 与 MCERP ≥ 1.5.0 注入）
// 伺服时把占位符 __SOYS_CONTEXT__ 替换为服务器环境原语 JSON；src/soys/context.js 校验的 REQUIRED_FIELDS 为：
//   scheme, host, port, apiPrefix, pluginsPrefix, apiFullPrefix, pageFullPrefix,
//   pageBase, webResourcePrefix, spaFallback, erpModuleId, erpModuleRoot
// （v6 起 erpModuleId / erpModuleRoot 由契约直接下发，分别对应模块标识 CustomPanel-ERP 与模块路由根 /custompanelerp；
//   页面 URL 段 moduleRoot = /custompanel-erp 来自 PanelExpansion.pageDirRoot()，不在契约内，见 src/soys/context.js）
// 换服务器 / 改 api-prefix 后无需改动任何前端代码，重新请求即自动适配。
window.SOYS_CONTEXT = typeof __SOYS_CONTEXT__ !== 'undefined' ? __SOYS_CONTEXT__ : null;

// HTML 资源引用改写排除列表（前缀匹配）：
// /api 为 SOYS API 保留前缀（默认已排除）；/prod-api 为应用 API 前缀，必须显式声明，
// 避免 index.html 中的 API 请求被改写为插件资源路径。
window.SOYS_CONTEXT_EXCLUDES = ["/prod-api", "/api"];
