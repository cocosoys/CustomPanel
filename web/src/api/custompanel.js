import request from '@/utils/request'

/**
 * CustomPanel 插件 API 封装
 * baseURL 由 SOYS 契约注入（生产 = /api/plugins/CustomPanel，开发 = VUE_APP_BASE_API 代理）
 * 路径与后端 Controller 类级前缀一一对应：/panel/page、/panel/action、/panel/layout、/panel/event、/panel/record、/panel/managed
 */

/* ================= 页面定义 ================= */
export function listPage(params) {
  return request({ url: '/panel/page/list', method: 'get', params })
}
/** 存储模式选项（后端 PanelPage.StoreMode 单源下发：{value,label,desc,needEntity}） */
export function storeModeOptions() {
  return request({ url: '/panel/page/store-modes', method: 'get' })
}
/** 页面定义聚合（Schema）：page + fields + actions 一次拉取，驱动渲染器 */
export function schemaPage(pageId) {
  return request({ url: '/panel/page/schema/' + pageId, method: 'get' })
}
export function getPage(pageId) {
  return request({ url: '/panel/page/' + pageId, method: 'get' })
}
export function addPage(data) {
  return request({ url: '/panel/page', method: 'post', data })
}
export function editPage(pageId, data) {
  return request({ url: '/panel/page/' + pageId, method: 'put', data })
}
export function removePage(pageIds) {
  return request({ url: '/panel/page/' + pageIds, method: 'delete' })
}

/* ================= 动作定义 ================= */
export function listAction(params) {
  return request({ url: '/panel/action/list', method: 'get', params })
}
/** 动作类型选项（后端 PanelAction.ActionType 单源下发：{value,label}） */
export function actionTypeOptions() {
  return request({ url: '/panel/action/types', method: 'get' })
}
export function getAction(actionId) {
  return request({ url: '/panel/action/' + actionId, method: 'get' })
}
export function addAction(data) {
  return request({ url: '/panel/action', method: 'post', data })
}
export function editAction(actionId, data) {
  return request({ url: '/panel/action/' + actionId, method: 'put', data })
}
export function removeAction(actionIds) {
  return request({ url: '/panel/action/' + actionIds, method: 'delete' })
}
/** 执行动作（COMMAND/HTTP/INTERNAL 由后端按类型同步真实执行并返回结果；data 可带 recordId/params 参与占位符插值） */
export function executeAction(actionId, data) {
  return request({ url: '/panel/action/execute/' + actionId, method: 'post', data, timeout: 60000 })
}
/**
 * 执行设计器内联命令（仅 HTTP / INTERNAL，COMMAND 后端强拒绝）。
 * data = { type, target, params, pageId, recordId }，不落库。
 */
export function executeInline(data) {
  return request({ url: '/panel/action/execute-inline', method: 'post', data, timeout: 60000 })
}

/* ================= 页面设计器 · 布局（confJson 单源） ================= */
/** 运行态读取：只返回最新已发布（PUBLISHED）布局 */
export function layoutDetail(pageId) {
  return request({ url: '/panel/layout/detail/' + pageId, method: 'get' })
}
/** 设计器编辑视图：返回版本号最大的布局（含 DRAFT），避免保存草稿后被旧发布版覆盖画布 */
export function layoutDesignerDetail(pageId) {
  return request({ url: '/panel/layout/designer-detail/' + pageId, method: 'get' })
}
/**
 * 设计器上限与选项（后端 config.yml designer.max-* 的运行时值 + 触发时机 / 内联类型枚举）。
 * 前端只做展示与保存前预校验，唯一判定权在后端；前端不自持阈值或枚举硬编码拷贝。
 */
export function layoutLimits() {
  return request({ url: '/panel/layout/limits', method: 'get' })
}
export function saveLayout(data) {
  return request({ url: '/panel/layout/save', method: 'post', data })
}
/** 直接发布指定页最新已保存版本（旧管理入口保留） */
export function publishLayout(pageId) {
  return request({ url: '/panel/layout/publish/' + pageId, method: 'put' })
}
/** 一键发布当前画布内容：把当前 formConf + fields 直接生成为新的 PUBLISHED 版本（旧 PUBLISHED 降为 DRAFT） */
export function publishCurrentLayout(data) {
  return request({ url: '/panel/layout/publish-current', method: 'post', data })
}
export function removeLayout(layoutId) {
  return request({ url: '/panel/layout/remove/' + layoutId, method: 'delete' })
}

/* ================= 页面设计器 · 事件绑定 ================= */
export function listEvent(params) {
  return request({ url: '/panel/event/list', method: 'get', params })
}
export function getEvent(eventId) {
  return request({ url: '/panel/event/detail/' + eventId, method: 'get' })
}
export function addEvent(data) {
  return request({ url: '/panel/event/add', method: 'post', data })
}
export function editEvent(eventId, data) {
  return request({ url: '/panel/event/update/' + eventId, method: 'put', data })
}
export function removeEvent(eventIds) {
  return request({ url: '/panel/event/remove/' + eventIds, method: 'delete' })
}

/* ================= 自由模式记录 ================= */
export function listRecord(params) {
  return request({ url: '/panel/record/list', method: 'get', params })
}
export function getRecord(recordId) {
  return request({ url: '/panel/record/' + recordId, method: 'get' })
}
export function addRecord(data) {
  return request({ url: '/panel/record', method: 'post', data })
}
export function editRecord(recordId, data) {
  return request({ url: '/panel/record/' + recordId, method: 'put', data })
}
export function removeRecord(recordIds) {
  return request({ url: '/panel/record/' + recordIds, method: 'delete' })
}

/* ================= 托管实体（MANAGED） ================= */
/** 已注册托管实体名列表（驱动页面绑定下拉与渲染器数据通道） */
export function listManagedEntities() {
  return request({ url: '/panel/managed/entities', method: 'get' })
}
export function managedList(entityName, params) {
  return request({ url: '/panel/managed/' + entityName + '/list', method: 'get', params })
}
export function managedGet(entityName, id, params) {
  return request({ url: '/panel/managed/' + entityName + '/' + id, method: 'get', params })
}
export function managedAdd(entityName, data) {
  return request({ url: '/panel/managed/' + entityName, method: 'post', data })
}
export function managedUpdate(entityName, id, data) {
  return request({ url: '/panel/managed/' + entityName + '/' + id, method: 'put', data })
}
export function managedRemove(entityName, ids, params) {
  return request({ url: '/panel/managed/' + entityName + '/' + ids, method: 'delete', params })
}
