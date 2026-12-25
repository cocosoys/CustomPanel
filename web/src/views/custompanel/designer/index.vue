<template>
  <div class="designer-page">
    <!-- 顶部工具条 -->
    <div class="designer-toolbar">
      <div class="toolbar-left">
        <span class="toolbar-label">编辑页面</span>
        <el-select v-model="pageId" filterable placeholder="选择要设计的页面" style="width: 240px"
                   @change="onPageChange">
          <el-option v-for="p in pages" :key="p.pageId" :label="p.pageName + '（' + p.pageKey + '）'"
                     :value="p.pageId" />
        </el-select>
        <el-tag v-if="currentPage && currentPage.storeMode" size="mini" :type="modeTag(currentPage.storeMode)">
          {{ modeLabel(currentPage.storeMode) }}
        </el-tag>
        <el-tag v-if="layoutMeta.version" size="mini" :type="layoutMeta.status === 'PUBLISHED' ? 'success' : 'warning'">
          {{ layoutMeta.status === 'PUBLISHED' ? ('已发布 v' + layoutMeta.version) : ('草稿 v' + layoutMeta.version + '（未发布，运行端仍读已发布版）') }}
        </el-tag>
        <span v-else class="toolbar-meta">尚未保存布局</span>
      </div>
      <div class="toolbar-right">
        <span v-if="maxFields != null" class="limit-hint">{{ fieldCount }}/{{ maxFields }} 控件 · {{ confBytes }}/{{ maxConfBytes }} 字节</span>
        <span v-else class="limit-hint">{{ fieldCount }} 控件 · {{ confBytes }} 字节（上限未下发）</span>
        <el-button size="mini" icon="el-icon-view" :disabled="!fieldList.length" @click="openPreview">预览</el-button>
        <el-button size="mini" icon="el-icon-download" :disabled="!fieldList.length" @click="openExport">导出 SFC</el-button>
        <el-button size="mini" icon="el-icon-link" :disabled="!pageId" @click="addEventFor(null, '')">新增事件</el-button>
        <el-button size="mini" type="primary" icon="el-icon-upload2" :disabled="!pageId"
                   :loading="saving" @click="saveDraft">保存草稿</el-button>
        <el-button size="mini" type="success" icon="el-icon-check" :disabled="!pageId"
                   :loading="publishing" @click="publishLayout">发布</el-button>
      </div>
    </div>

    <div v-loading="loading" class="designer-body">
      <!-- 左：组件面板 -->
      <aside class="panel panel-left">
        <div class="panel-head"><i class="el-icon-menu" /> 组件库</div>
        <el-scrollbar class="panel-scroll" wrap-class="panel-scroll-wrap">
          <div v-for="group in componentGroups" :key="group.name" class="comp-group">
            <div class="comp-group-title">{{ group.name }}</div>
            <draggable :group="{ name: 'designer-fields', pull: 'clone', put: false }"
                       :sort="false" :clone="handleClone" :animation="150" class="comp-grid">
              <div v-for="(c, ci) in group.items" :key="group.name + '-' + (c.tag || c.layout) + '-' + ci"
                   class="comp-item" :title="'拖入画布：' + c.label">
                <i :class="'el-icon-' + (c.tagIcon || 'document')" />
                <span>{{ c.label }}</span>
              </div>
            </draggable>
          </div>
          <el-alert type="info" :closable="false" class="comp-tip"
                    title="拖拽组件到中间画布，点击画布中的组件编辑右侧属性。按钮的 vModel 仅作事件标识，不写入表单数据。" />
        </el-scrollbar>
      </aside>

      <!-- 中：画布 -->
      <main class="panel panel-center">
        <div class="panel-head">
          <i class="el-icon-edit-outline" /> 画布
          <span class="canvas-hint">拖动排序 · 悬浮操作复制/删除</span>
        </div>
        <el-scrollbar class="panel-scroll" wrap-class="panel-scroll-wrap">
          <div class="canvas-paper">
            <div class="canvas-title">{{ currentPage ? currentPage.pageName : '未选择页面' }}</div>
            <el-form :label-width="formConf.labelWidth + 'px'" :label-position="formConf.labelPosition || 'right'"
                     :size="formConf.size || 'medium'" class="canvas-form" @submit.native.prevent>
              <draggable v-model="fieldList" group="designer-fields" handle=".drag-handle"
                         :animation="180" ghost-class="ghost-field" class="canvas-list">
                <div v-for="(f, idx) in fieldList" :key="f.__uid"
                     class="canvas-field" :class="{ 'is-active': activeUid === f.__uid }"
                     @click="selectField(f)">
                  <div class="field-toolbar">
                    <i class="el-icon-rank drag-handle" title="拖动排序" />
                    <span class="field-tag">{{ f.label || f.tag }}（{{ f.vModel }}）</span>
                    <el-tag v-if="isButtonField(f)" size="mini" type="info">按钮</el-tag>
                    <i class="el-icon-document-copy" title="复制" @click.stop="copyField(idx)" />
                    <i class="el-icon-delete" title="删除" @click.stop="removeField(idx)" />
                  </div>
                  <div class="field-preview" @click.stop="selectField(f)">
                    <el-form-item :label="isButtonField(f) ? '' : (f.label || '')"
                                  :label-width="isButtonField(f) ? '0px' : undefined">
                      <FormRender v-if="f.tag" :conf="renderConf(f)" />
                      <div v-else class="layout-placeholder">{{ f.layout || '未知控件' }}</div>
                    </el-form-item>
                  </div>
                </div>
              </draggable>
              <div v-if="!fieldList.length" class="canvas-empty">
                <i class="el-icon-plus" />
                <span>从左侧拖入组件开始设计</span>
              </div>
            </el-form>
          </div>
        </el-scrollbar>
      </main>

      <!-- 右：属性 / 事件 / 表单面板 -->
      <aside class="panel panel-right">
        <el-tabs v-model="rightTab" class="right-tabs">
          <el-tab-pane label="属性" name="prop">
            <el-scrollbar class="panel-scroll" wrap-class="panel-scroll-wrap">
              <div v-if="!activeField" class="prop-empty">请先在画布中选择一个组件</div>
              <div v-else class="prop-form">
                <el-form label-width="76px" size="mini">
                  <el-form-item label="标签"><el-input v-model="activeField.label" @input="touchField" /></el-form-item>
                  <el-form-item label="字段标识">
                    <el-input v-model="activeField.vModel"
                              :placeholder="isButtonField(activeField) ? '按钮事件标识（唯一）' : '表单字段名（唯一）'">
                      <template slot="prepend">vModel</template>
                    </el-input>
                    <div v-if="isButtonField(activeField)" class="form-tip">
                      按钮的 vModel 仅用于 onClick 事件的「目标组件」标识，不会进入表单数据、表格列或 schema.fields。
                    </div>
                  </el-form-item>
                  <el-form-item label="占位宽度">
                    <el-select v-model="activeField.span" style="width:100%">
                      <el-option v-for="s in spanOptions" :key="s" :label="s + ' / 24'" :value="s" />
                    </el-select>
                  </el-form-item>

                  <template v-if="isButtonField(activeField)">
                    <el-form-item label="按钮文案">
                      <el-input v-model="activeField.default" placeholder="按钮上显示的文字" />
                    </el-form-item>
                  </template>
                  <template v-else>
                    <el-form-item label="默认值">
                      <el-input v-model="activeField.defaultValue" placeholder="留空则无默认值" />
                    </el-form-item>
                    <el-form-item label="提示文字">
                      <el-input v-model="activeField.placeholder" />
                    </el-form-item>
                  </template>

                  <el-form-item label="必填">
                    <el-switch v-model="activeField.required" :disabled="isButtonField(activeField)" />
                  </el-form-item>
                  <el-form-item label="禁用">
                    <el-switch v-model="activeField.disabled" />
                  </el-form-item>
                  <el-form-item label="列表展示">
                    <el-switch v-model="activeField.showInList" :disabled="isButtonField(activeField)" />
                  </el-form-item>

                  <!-- 选项配置 -->
                  <div v-if="hasOptions(activeField)" class="prop-section">
                    <div class="prop-section-title">
                      选项
                      <el-button size="mini" type="text" icon="el-icon-plus" @click="addOption">添加</el-button>
                    </div>
                    <div v-for="(o, oi) in activeField.options" :key="oi" class="option-row">
                      <el-input v-model="o.label" size="mini" placeholder="显示" />
                      <el-input v-model="o.value" size="mini" placeholder="值" />
                      <i class="el-icon-delete" @click="activeField.options.splice(oi, 1)" />
                    </div>
                  </div>

                  <!-- 校验正则（按钮不参与表单校验） -->
                  <div v-if="!isButtonField(activeField)" class="prop-section">
                    <div class="prop-section-title">校验正则</div>
                    <el-input v-model="patternText" size="mini" placeholder="如 ^[a-z]+$（留空不校验）"
                              @change="applyPattern" />
                  </div>

                  <!-- 事件快捷 -->
                  <div class="prop-section">
                    <div class="prop-section-title">该组件事件</div>
                    <el-button size="mini" plain icon="el-icon-link" @click="addEventFor(activeField, 'onChange')">值变化</el-button>
                    <el-button size="mini" plain icon="el-icon-thumb" @click="addEventFor(activeField, 'onClick')">点击</el-button>
                  </div>
                </el-form>
              </div>
            </el-scrollbar>
          </el-tab-pane>

          <el-tab-pane label="事件" name="event">
            <div class="event-pane-head">
              <el-button size="mini" type="primary" plain icon="el-icon-plus" @click="addEventFor(null, '')">新增事件</el-button>
            </div>
            <el-scrollbar class="panel-scroll" wrap-class="panel-scroll-wrap">
              <div v-if="!eventList.length" class="prop-empty">尚无事件，点击「新增事件」绑定动作或内联接口</div>
              <div v-for="e in eventList" :key="e.eventId || e.__uid" class="event-card">
                <div class="event-card-head">
                  <span class="event-name">{{ e.name || '未命名事件' }}</span>
                  <el-switch v-model="e.enabledBool" size="mini" @change="toggleEventEnabled(e)" />
                  <i class="el-icon-edit" title="编辑" @click="editEventRow(e)" />
                  <i class="el-icon-delete" title="删除" @click="deleteEventRow(e)" />
                </div>
                <div class="event-card-meta">
                  <el-tag size="mini" :title="e.trigger">{{ triggerLabel(e.trigger) }}</el-tag>
                  <span v-if="e.targetKey">目标：{{ e.targetKey }}</span>
                  <span v-else>页面级</span>
                </div>
                <div class="event-card-meta">
                  <el-tag v-if="e.inlineType" size="mini" type="warning">内联 {{ e.inlineType }}</el-tag>
                  <el-tag v-else-if="e.actionId" size="mini" type="success">动作：{{ actionLabel(e.actionId) }}</el-tag>
                  <span v-if="e.conditionJson" class="cond-flag" :title="e.conditionJson">有条件</span>
                </div>
              </div>
            </el-scrollbar>
          </el-tab-pane>

          <el-tab-pane label="表单" name="form">
            <el-scrollbar class="panel-scroll" wrap-class="panel-scroll-wrap">
              <div class="prop-form">
                <el-form label-width="86px" size="mini">
                  <el-form-item label="标签宽度"><el-input-number v-model="formConf.labelWidth" :min="40" :max="200" size="mini" /></el-form-item>
                  <el-form-item label="尺寸">
                    <el-select v-model="formConf.size" size="mini" style="width:100%">
                      <el-option label="medium" value="medium" /><el-option label="small" value="small" /><el-option label="mini" value="mini" />
                    </el-select>
                  </el-form-item>
                  <el-form-item label="标签位置">
                    <el-select v-model="formConf.labelPosition" size="mini" style="width:100%">
                      <el-option label="右" value="right" /><el-option label="上" value="top" /><el-option label="左" value="left" />
                    </el-select>
                  </el-form-item>
                  <el-form-item label="栏间距"><el-input-number v-model="formConf.gutter" :min="0" :max="40" size="mini" /></el-form-item>
                  <el-form-item label="整表禁用"><el-switch v-model="formConf.disabled" /></el-form-item>
                  <div class="form-tip">
                    运行端新增/修改弹窗底部固定显示「确定 / 取消」，并应用以上标签宽度、标签位置、尺寸、栏间距与整表禁用配置。
                  </div>
                </el-form>
              </div>
            </el-scrollbar>
          </el-tab-pane>
        </el-tabs>
      </aside>
    </div>

    <!-- 预览弹窗：与运行端同一套 FormRender / 栅格 / 规则，事件仅本地模拟命中不执行 -->
    <el-dialog title="页面预览（本地模拟事件命中，不执行真实动作 / 命令 / HTTP 请求）"
               :visible.sync="previewVisible" width="780px" append-to-body>
      <el-alert type="warning" :closable="false" class="export-tip"
                title="控件渲染、栅格与校验规则与运行端一致；按钮/控件事件仅匹配 trigger、targetKey 与条件并记入下方日志，绝不发出真实请求。" />
      <el-form ref="previewForm" :model="previewModel" :rules="previewRules"
               :label-width="previewLabelWidth" :label-position="formConf.labelPosition || 'right'"
               :size="formConf.size || 'medium'" :disabled="!!formConf.disabled" @submit.native.prevent>
        <el-row :gutter="previewGutter">
          <el-col v-for="(f, idx) in previewFields" :key="'pv-' + (f.vModel || idx)"
                  :span="Number(f.span || formConf.span || 24)">
            <el-form-item :label="isButtonField(f) ? '' : f.label"
                          :label-width="isButtonField(f) ? '0px' : undefined"
                          :prop="isButtonField(f) ? undefined : f.vModel"
                          :rules="isButtonField(f) ? [] : previewRules[f.vModel]">
              <FormRender :conf="f" :value="isButtonField(f) ? undefined : previewModel[f.vModel]"
                          @input="onPreviewInput(f, $event)"
                          @change="onPreviewFieldChange(f, $event)" @click="onPreviewFieldClick(f)" />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>

      <div class="preview-sim-bar">
        <el-button size="mini" type="primary" plain icon="el-icon-upload" @click="simulateSubmit">模拟提交（beforeSubmit / afterSubmit）</el-button>
        <el-button size="mini" plain icon="el-icon-refresh-left" @click="simulateLoad">重放 onLoad</el-button>
        <el-button size="mini" type="text" :disabled="!previewLog.length" @click="previewLog = []">清空日志</el-button>
      </div>
      <div class="preview-log-box">
        <div class="preview-log-title">事件模拟日志（{{ previewLog.length }}）</div>
        <div v-if="!previewLog.length" class="preview-log-empty">
          操作上方控件（改值、点击）或点击「模拟提交」，这里会列出被 pickEvents 匹配的事件及条件求值结果
        </div>
        <div v-for="(log, i) in previewLog" :key="'pl-' + i" class="preview-log-item">
          <el-tag size="mini" :type="log.hit ? 'success' : 'info'">{{ log.hit ? '条件通过' : '条件未过' }}</el-tag>
          <span class="log-time">{{ log.time }}</span>
          <span class="log-trigger">[{{ log.trigger }}]</span>
          <span class="log-name">{{ log.name }}</span>
          <div class="log-detail">{{ log.detail }}</div>
        </div>
      </div>
      <div slot="footer" class="preview-footer">
        <span class="preview-foot-tip">说明：beforeSubmit 真实运行可因接口报错或返回 blocked=true 阻断；预览不调用接口，无法预检服务端返回的 blocked 值。</span>
        <el-button @click="previewVisible = false">关闭</el-button>
      </div>
    </el-dialog>

    <!-- 事件编辑弹窗 -->
    <el-dialog :title="eventEditing.eventId ? '编辑事件' : '新增事件'" :visible.sync="eventDialogVisible"
               width="620px" append-to-body>
      <el-form :model="eventEditing" label-width="92px" size="mini">
        <el-form-item label="事件名称"><el-input v-model="eventEditing.name" placeholder="便于识别的名称" /></el-form-item>
        <el-form-item label="触发时机">
          <el-select v-model="eventEditing.trigger" style="width:100%" placeholder="选择触发时机（后端 limits 下发）">
            <el-option v-for="t in triggerOptions" :key="t.value" :label="t.label + ' · ' + t.value" :value="t.value" />
          </el-select>
          <div v-if="!triggerOptions.length" class="form-tip">触发时机枚举未加载：请确认当前账号有 custompanel-erp:layout:query 权限并刷新页面。</div>
        </el-form-item>
        <el-form-item label="目标组件">
          <el-select v-model="eventEditing.targetKey" clearable filterable placeholder="留空 = 页面级（该触发器下任意目标均命中）" style="width:100%">
            <el-option label="页面级 / 留空（匹配该触发器全部事件）" value="" />
            <el-option v-for="f in bindableFields" :key="'tk-' + f.__uid"
                       :label="(f.label || f.tag) + '（' + f.vModel + '）'" :value="f.vModel" />
          </el-select>
          <div class="form-tip">指定组件时：触发该组件事件或页面级（targetKey 留空）事件；页面级触发（onLoad/beforeSubmit/afterSubmit 留空）会匹配该触发器下全部启用事件。</div>
        </el-form-item>
        <el-form-item label="执行方式">
          <el-radio-group v-model="eventEditing.mode">
            <el-radio label="action">绑定动作</el-radio>
            <el-radio label="inline">内联调用</el-radio>
          </el-radio-group>
          <div class="form-tip">设计器保存时「绑定动作」与「内联调用」二选一互斥写入；若历史数据同时存在两者，运行时优先执行内联。</div>
        </el-form-item>
        <el-form-item v-if="eventEditing.mode === 'action'" label="动作">
          <el-select v-model="eventEditing.actionId" filterable placeholder="选择已配置动作（可在「动作管理」新建）" style="width:100%">
            <el-option v-for="a in actionList" :key="a.actionId" :label="a.actionName + '（' + a.actionType + ' · ' + a.actionKey + '）'"
                       :value="a.actionId" />
          </el-select>
          <div class="form-tip">支持绑定本页或其它页面已配置的动作（跨页绑定不限制）；动作自身权限、二次确认在执行端生效（事件触发不弹动作二次确认框）。</div>
        </el-form-item>
        <template v-else>
          <el-form-item label="内联类型">
            <el-select v-model="eventEditing.inlineType" style="width:100%" placeholder="选择内联类型">
              <el-option v-for="t in inlineTypeOptions" :key="t.value" :label="t.label + ' ' + t.value" :value="t.value" />
            </el-select>
            <div class="form-tip">{{ inlineTypeTip }}</div>
          </el-form-item>
          <el-form-item label="调用目标">
            <el-input v-model="eventEditing.inlineTarget" type="textarea" :rows="3"
                      :placeholder="inlineTargetPlaceholder" />
            <div v-if="maxInlineTargetBytes != null" class="form-tip">长度上限：{{ maxInlineTargetBytes }} 字节（UTF-8，后端 config.yml 下发）。</div>
          </el-form-item>
        </template>
        <el-form-item label="条件 JSON">
          <el-input v-model="eventEditing.conditionJson" type="textarea" :rows="3"
                    placeholder='如 {"op":"and","rules":[{"field":"status","eq":"1"}]}（留空恒真）' />
          <div class="form-tip">
            运算符：eq / ne / gt / gte / lt / lte / contains / in（in 值为数组）；组合符 op：and / or（可嵌套，深度≤5、单层≤50 条）。
            可用字段限当前页数据控件 vModel 及 pageId / recordId / operator；留空恒真，格式错误、未知运算符、字段不在白名单或条件不满足均不触发（失败关闭）。
          </div>
        </el-form-item>
        <el-form-item label="优先级"><el-input-number v-model="eventEditing.priority" :min="0" size="mini" />
          <span class="inline-unit-tip">数值越小越先执行</span>
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button @click="eventDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="eventSaving" @click="submitEvent">保存事件</el-button>
      </div>
    </el-dialog>

    <!-- 导出 SFC 弹窗 -->
    <el-dialog title="导出 Vue 组件（SFC）" :visible.sync="exportVisible" width="620px" append-to-body>
      <el-alert type="info" :closable="false" class="export-tip"
                title="导出为二次开发参考源码（弹窗 modal 风格），不回灌运行时；运行时以 confJson 为准。" />
      <el-input v-model="exportCode" type="textarea" :rows="16" readonly class="export-code" />
      <div slot="footer">
        <el-button @click="exportVisible = false">关闭</el-button>
        <el-button type="primary" icon="el-icon-download" @click="downloadSfc">下载 .vue</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import draggable from 'vuedraggable'
import FormRender from '@/utils/generator/render'
import {
  formConf as defaultFormConf, inputComponents, selectComponents, layoutComponents, SPAN_OPTIONS
} from '@/utils/generator/config'
import { makeUpHtml, vueTemplate, vueScript, cssStyle } from '@/utils/generator/html'
import { makeUpJs } from '@/utils/generator/js'
import { makeUpCss } from '@/utils/generator/css'
import {
  DESIGNER_META, flattenFields, isDataField, renderableFields, buildFormModel, buildRules
} from '@/utils/generator/adapter'
import { pickEvents, evalCondition } from '@/utils/panelEvent'
import {
  listPage, saveLayout, publishCurrentLayout, layoutDesignerDetail, layoutLimits,
  listEvent, addEvent, editEvent, removeEvent, listAction, storeModeOptions as fetchStoreModeOptions
} from '@/api/custompanel'

/** 内联目标填写示例（仅文案提示；可选内联类型集合由后端 limits.inlineTypes 下发） */
const INLINE_TARGET_HINTS = {
  HTTP: '如 GET https://example.com/api?name={字段vModel}（可加 GET/POST 等方法头，默认 GET；{fieldKey} 替换值自动 URL 编码）',
  INTERNAL: '如 /panel/page/list 或 POST /panel/record（自动补 /api/plugins/CustomPanel 前缀；也可写 /api/plugins/<插件>/... 全路径）'
}

let uidSeed = 1
function nextUid() { return 'f_' + Date.now().toString(36) + '_' + (uidSeed++) }

function utf8Bytes(text) {
  try { return new Blob([String(text == null ? '' : text)]).size } catch (e) { return String(text || '').length }
}

export default {
  name: 'CustomPanelDesigner',
  components: { draggable, FormRender },
  data() {
    return {
      loading: false,
      saving: false,
      publishing: false,
      pageId: undefined,
      pages: [],
      modeOptions: [],
      formConf: Object.assign({}, defaultFormConf),
      fieldList: [],
      spanOptions: SPAN_OPTIONS,
      activeUid: undefined,
      rightTab: 'prop',
      layoutMeta: { layoutId: null, version: 0, status: 'NONE' },
      maxFields: null,      // 由 /panel/layout/limits 下发；null = 未取到，不预校验
      maxConfBytes: null,
      maxInlineTargetBytes: null,
      // 事件（触发时机与内联类型枚举全部由后端 limits 下发，不在前端硬编码）
      eventList: [],
      triggerOptions: [],
      inlineTypeOptions: [],
      eventDialogVisible: false,
      eventSaving: false,
      eventEditing: this.emptyEvent(),
      // 动作库
      actionList: [],
      // 预览 / 导出
      previewVisible: false,
      previewModel: {},
      previewLog: [],
      exportVisible: false,
      exportCode: ''
    }
  },
  computed: {
    componentGroups() {
      // 只把带 tag 的叶子组件放进拖拽面板（rowFormItem 等无 tag 容器不进拖拽项，遗留容器加载时拍平）
      return [
        { name: '基础输入', items: inputComponents },
        { name: '选择 / 日期', items: selectComponents },
        { name: '按钮与操作', items: layoutComponents.filter(c => c.tag) }
      ]
    },
    currentPage() {
      return this.pages.find(p => p.pageId === this.pageId) || null
    },
    activeField() {
      return this.fieldList.find(f => f.__uid === this.activeUid) || null
    },
    bindableFields() {
      // 所有有 vModel 的控件（含按钮）都可作为事件 targetKey；vModel 在加载与克隆时保证非空
      return this.fieldList.filter(f => f && f.tag && f.vModel)
    },
    fieldCount() {
      return this.fieldList.length
    },
    confBytes() {
      try {
        return utf8Bytes(JSON.stringify(this.serializeFields()))
      } catch (e) {
        return 0
      }
    },
    inlineTypeTip() {
      if (!this.inlineTypeOptions.length) {
        return '内联类型枚举未加载（检查 layout:query 权限）；内联不支持后台控制台命令，后台命令请到「动作管理」绑定动作。'
      }
      const labels = this.inlineTypeOptions.map(t => t.label + '(' + t.value + ')').join('、')
      return '内联仅支持 ' + labels + '（后端单源下发）；后台控制台命令不支持内联，请到「动作管理」配置后在此绑定动作。'
    },
    inlineTargetPlaceholder() {
      return INLINE_TARGET_HINTS[this.eventEditing.inlineType] || 'URL 或内部接口路径（可加 HTTP 方法头；支持 {fieldKey} 插值）'
    },
    patternText: {
      get() {
        const f = this.activeField
        if (!f || !Array.isArray(f.regList) || !f.regList.length) return ''
        const p = f.regList[0]
        return typeof p === 'string' ? p : (p && p.pattern) || ''
      },
      set() { /* 由 applyPattern 处理 */ }
    },
    // ===== 预览计算属性（与运行页 render/index.vue 完全同源） =====
    previewFields() {
      return renderableFields(this.serializeFields())
    },
    previewRules() {
      return buildRules(this.serializeFields())
    },
    previewLabelWidth() {
      const w = this.formConf && this.formConf.labelWidth
      return w !== undefined && w !== null && w !== '' ? String(w) + 'px' : '120px'
    },
    previewGutter() {
      const g = this.formConf && this.formConf.gutter
      return g !== undefined && g !== null && g !== '' ? Number(g) : 0
    },
    previewAllowedFields() {
      const keys = []
      const push = k => { if (k && keys.indexOf(k) < 0) keys.push(k) }
      this.previewFields.forEach(f => { if (isDataField(f)) push(f.vModel) })
      ;['pageId', 'recordId', 'operator'].forEach(push)
      return keys
    }
  },
  created() {
    this.pageId = this.$route.query.pageId ? Number(this.$route.query.pageId) : undefined
    this.loadLimits()
    this.loadModeOptions()
    this.loadPages()
    this.loadActions()
    if (this.pageId) this.loadLayout()
  },
  methods: {
    isButtonField(f) { return !!(f && f.tag === 'el-button') },
    isDataField,
    modeLabel(value) {
      for (let i = 0; i < this.modeOptions.length; i++) {
        if (this.modeOptions[i].value === value) return this.modeOptions[i].label
      }
      return value || '-'
    },
    modeTag(value) {
      const palette = ['success', 'warning', 'info', 'primary']
      for (let i = 0; i < this.modeOptions.length; i++) {
        if (this.modeOptions[i].value === value) return palette[i % palette.length]
      }
      return 'info'
    },
    loadModeOptions() {
      fetchStoreModeOptions().then(res => {
        this.modeOptions = Array.isArray(res.data) ? res.data : []
      }).catch(() => { this.modeOptions = [] })
    },
    /**
     * 拉取后端上限与枚举（config.yml designer.max-* + PanelEnums 触发时机/内联类型）。
     * 上限未取到时不做前端数值预校验，由后端 save()/publishCurrent() 判错。
     */
    loadLimits() {
      layoutLimits().then(res => {
        const d = res.data || {}
        this.maxFields = typeof d.maxFields === 'number' ? d.maxFields : null
        this.maxConfBytes = typeof d.maxConfBytes === 'number' ? d.maxConfBytes : null
        this.maxInlineTargetBytes = typeof d.maxInlineTargetBytes === 'number' ? d.maxInlineTargetBytes : null
        this.triggerOptions = Array.isArray(d.triggers) ? d.triggers : []
        this.inlineTypeOptions = Array.isArray(d.inlineTypes) ? d.inlineTypes : []
      }).catch(() => {
        this.maxFields = null
        this.maxConfBytes = null
        this.maxInlineTargetBytes = null
        this.triggerOptions = []
        this.inlineTypeOptions = []
        console.warn('[CustomPanel] 设计器 limits/枚举未取到，请确认 layout:query 权限；数值上限交由后端判定')
      })
    },
    emptyEvent() {
      // data() 初始化阶段 this.triggerOptions 尚未挂载，必须做安全兜底；后续 addEventFor 会取到已加载的 options[0]
      const trigOpts = this.triggerOptions || []
      const inlineOpts = this.inlineTypeOptions || []
      return {
        eventId: null, __uid: null, name: '',
        trigger: trigOpts.length ? trigOpts[0].value : '',
        targetKey: '',
        mode: 'action', actionId: null,
        inlineType: inlineOpts.length ? inlineOpts[0].value : '',
        inlineTarget: '',
        conditionJson: '', priority: 0, enabled: '1', enabledBool: true
      }
    },
    triggerLabel(value) {
      for (let i = 0; i < this.triggerOptions.length; i++) {
        if (this.triggerOptions[i].value === value) return this.triggerOptions[i].label
      }
      return value || '-'
    },
    actionLabel(actionId) {
      for (let i = 0; i < this.actionList.length; i++) {
        if (this.actionList[i].actionId === actionId) return this.actionList[i].actionName
      }
      return '#' + actionId
    },
    loadPages() {
      listPage({ pageNum: 1, pageSize: 500 }).then(res => {
        this.pages = res.rows || []
        if (!this.pageId && this.pages.length) {
          this.pageId = this.pages[0].pageId
          this.loadLayout()
        }
      })
    },
    loadActions() {
      listAction({ pageNum: 1, pageSize: 500 }).then(res => { this.actionList = res.rows || [] }).catch(() => {})
    },
    onPageChange() {
      this.activeUid = undefined
      this.loadLayout()
    },
    /**
     * 读取设计器编辑视图：后端 designerDetail 返回版本号最大的布局（含 DRAFT），
     * 与只返回 PUBLISHED 的运行态 detail 隔离；加载时拍平遗留 rowFormItem 容器。
     */
    loadLayout() {
      if (!this.pageId) return
      this.loading = true
      layoutDesignerDetail(this.pageId).then(res => {
        const layout = res.data || null
        this.formConf = Object.assign({}, defaultFormConf, layout ? this.safeParse(layout.formConfJson, {}) : {})
        const raw = layout ? this.safeParse(layout.fieldsJson, []) : []
        const flat = flattenFields(Array.isArray(raw) ? raw : [])
        this.fieldList = flat.map(f => this.decorateField(f))
        this.layoutMeta = layout
          ? { layoutId: layout.layoutId != null ? layout.layoutId : null, version: layout.version || 0, status: layout.status || '' }
          : { layoutId: null, version: 0, status: 'NONE' }
        this.activeUid = undefined
        this.loadEvents()
        this.loading = false
      }).catch(() => { this.loading = false })
    },
    safeParse(json, fallback) {
      if (!json) return fallback
      try { return JSON.parse(json) } catch (e) { return fallback }
    },
    /** 载入字段补前端内部 uid 与非空 vModel（按钮 vModel 作事件标识；__uid 不落库） */
    decorateField(f) {
      const copy = Object.assign({}, f)
      copy.__uid = f.__uid || nextUid()
      if (f.span === undefined || f.span === null || f.span === '') copy.span = (this.formConf && this.formConf.span) || 24
      if (!copy.vModel || !String(copy.vModel).trim()) {
        const prefix = copy.tag === 'el-button' ? 'btn_' : 'field_'
        copy.vModel = this.uniqueVModel(prefix + copy.__uid, copy.__uid)
      } else {
        copy.vModel = String(copy.vModel).trim()
      }
      if (copy.tag === 'el-button') {
        if (!copy.label) copy.label = '按钮'
        if (copy.default === undefined || copy.default === null || copy.default === '') copy.default = copy.label
        copy.required = false
        copy.showInList = false
      }
      if (Array.isArray(f.options)) copy.options = f.options.map(o => Object.assign({}, o))
      if (Array.isArray(f.regList)) copy.regList = f.regList.slice()
      return copy
    },
    /** 生成当前 fieldList 中不重复的 vModel（excludeUid 允许排除自身） */
    uniqueVModel(base, excludeUid) {
      let candidate = String(base)
      let n = 2
      const used = val => this.fieldList.some(f => f && f.__uid !== excludeUid && f.vModel === val)
      while (used(candidate)) {
        candidate = base + '_' + (n++)
      }
      return candidate
    },
    // ===== 画布操作 =====
    /** 从左侧组件库克隆：clone 钩子返回的对象被插入画布数组 */
    cloneFromPalette(comp) {
      const base = Object.assign({}, comp)
      base.__uid = nextUid()
      base.layout = comp.layout || 'colFormItem'
      const prefix = base.tag === 'el-button' ? 'btn_' : 'field_'
      base.vModel = this.uniqueVModel(prefix + base.__uid, base.__uid)
      if (!base.label) base.label = comp.label || comp.tag
      base.span = base.span || (this.formConf && this.formConf.span) || 24
      if (base.tag === 'el-button') {
        if (!base.default) base.default = base.label || '按钮'
        base.required = false
        base.showInList = false
      }
      if (Array.isArray(comp.options)) base.options = comp.options.map(o => Object.assign({}, o))
      if (Array.isArray(comp.regList)) base.regList = comp.regList.slice()
      return base
    },
    handleClone(comp) { return this.cloneFromPalette(comp) },
    selectField(f) { this.activeUid = f.__uid },
    touchField() { /* 属性面板双向绑定即改，预留钩子 */ },
    copyField(idx) {
      const src = this.fieldList[idx]
      if (!src) return
      // 先算出与现有 fieldList 不冲突的新 vModel（复制时 src 仍在数组中）
      const prefix = src.tag === 'el-button' ? 'btn_' : 'field_'
      const copy = this.cloneFromPalette(src)
      // 若原字段有可读自定义前缀语义，沿用原 vModel 加 _copy 后缀并去重，避免每次复制都变成无意义随机串
      const baseV = src.vModel ? (src.vModel + '_copy') : (prefix + copy.__uid)
      copy.vModel = this.uniqueVModel(baseV, copy.__uid)
      copy.label = (src.label || '') + ' 副本'
      if (src.tag === 'el-button') copy.default = (src.default || src.label || '按钮') + ' 副本'
      this.fieldList.splice(idx + 1, 0, copy)
      this.activeUid = copy.__uid
    },
    removeField(idx) {
      const removed = this.fieldList.splice(idx, 1)[0]
      if (removed && removed.__uid === this.activeUid) this.activeUid = undefined
    },
    hasOptions(f) {
      return f && ['el-select', 'el-radio-group', 'el-checkbox-group', 'el-cascader'].indexOf(f.tag) >= 0
    },
    addOption() {
      if (!this.activeField) return
      if (!Array.isArray(this.activeField.options)) this.$set(this.activeField, 'options', [])
      this.activeField.options.push({ label: '新选项', value: 'value' + (this.activeField.options.length + 1) })
    },
    applyPattern(value) {
      if (!this.activeField) return
      const text = String(value || '').trim()
      if (!text) {
        this.$set(this.activeField, 'regList', [])
        return
      }
      try {
        new RegExp(text)
      } catch (e) {
        this.$message.error('正则表达式语法错误：' + e.message)
        return
      }
      this.$set(this.activeField, 'regList', [{ pattern: text, message: '格式不正确' }])
    },
    renderConf(f) {
      // 剔除设计器内部字段（统一引用 adapter.DESIGNER_META），避免落到 Element props 产生告警
      const conf = {}
      Object.keys(f || {}).forEach(k => {
        if (DESIGNER_META.indexOf(k) < 0 && k !== 'children') conf[k] = f[k]
      })
      if (conf.vModel === '' || conf.vModel === undefined || conf.vModel === null) delete conf.vModel
      if (conf.tag === 'el-button') {
        if (conf.default === undefined || conf.default === null || conf.default === '') conf.default = f.label || '按钮'
      } else if (['el-select', 'el-radio-group', 'el-checkbox-group', 'el-cascader'].indexOf(conf.tag) >= 0
                 && !Array.isArray(conf.options)) {
        conf.options = []
      }
      return conf
    },
    // ===== 序列化 / 保存 / 发布（草稿与发布严格分离） =====
    serializeFields() {
      return this.fieldList.map(f => {
        const out = {}
        Object.keys(f).forEach(k => { if (k !== '__uid') out[k] = f[k] })
        return out
      })
    },
    /** 保存前：补齐空 vModel、检查全画布 vModel 唯一、后端阈值预检 */
    validateBeforeSave() {
      // 补齐用户清空的 vModel（按钮与数据字段都保证非空）
      this.fieldList.forEach(f => {
        if (!f.vModel || !String(f.vModel).trim()) {
          const prefix = f.tag === 'el-button' ? 'btn_' : 'field_'
          f.vModel = this.uniqueVModel(prefix + f.__uid, f.__uid)
        } else {
          f.vModel = String(f.vModel).trim()
        }
      })
      const seen = {}
      const dups = []
      this.fieldList.forEach(f => {
        const v = f.vModel
        if (seen[v] && dups.indexOf(v) < 0) dups.push(v)
        seen[v] = true
      })
      if (dups.length) {
        this.$message.error('存在重复的字段标识 vModel：' + dups.join('、') + '（请改为唯一值后再保存/发布）')
        return false
      }
      if (this.maxFields != null && this.fieldCount > this.maxFields) {
        this.$message.error('控件数超限：' + this.fieldCount + ' > ' + this.maxFields)
        return false
      }
      if (this.maxConfBytes != null && this.confBytes > this.maxConfBytes) {
        this.$message.error('布局字段数据超限：' + this.confBytes + ' > ' + this.maxConfBytes + ' 字节')
        return false
      }
      return true
    },
    buildPayload(remark) {
      return {
        pageId: this.pageId,
        formConfJson: JSON.stringify(this.formConf),
        fieldsJson: JSON.stringify(this.serializeFields()),
        remark: remark || ''
      }
    },
    applyLayoutMeta(vo, fallbackStatus) {
      if (vo && typeof vo === 'object') {
        this.layoutMeta = {
          layoutId: vo.layoutId != null ? vo.layoutId : this.layoutMeta.layoutId,
          version: vo.version != null ? vo.version : this.layoutMeta.version,
          status: vo.status || fallbackStatus
        }
      } else {
        this.layoutMeta = Object.assign({}, this.layoutMeta, { status: fallbackStatus })
      }
    },
    /**
     * 保存草稿：仅落 DRAFT，不刷新画布（旧实现在保存后调 loadLayout 把未发布草稿盖回旧发布版或重排字段）。
     * 仅用接口返回的 VO 更新版本徽标，画布 fieldList / formConf 保持用户当前编辑内容。
     */
    saveDraft() {
      if (!this.pageId || !this.validateBeforeSave()) return
      this.saving = true
      saveLayout(this.buildPayload('设计器保存草稿')).then(res => {
        this.saving = false
        this.applyLayoutMeta(res.data, 'DRAFT')
        this.$message.success(res.msg || '草稿已保存（未发布，运行端仍读取已发布版本）')
      }).catch(() => { this.saving = false })
    },
    /** 一键发布当前画布：单次 publishCurrent 直接生成新 PUBLISHED 版本（旧 PUBLISHED 由后端降为 DRAFT） */
    publishLayout() {
      if (!this.pageId || !this.validateBeforeSave()) return
      this.$confirm('发布将把当前画布内容生成为新的已发布版本并立即对运行端生效（原发布版本转为历史草稿）。确认发布？', '发布确认', {
        confirmButtonText: '确定', cancelButtonText: '取消', type: 'warning'
      }).then(() => {
        this.publishing = true
        return publishCurrentLayout(this.buildPayload('设计器一键发布'))
      }).then(res => {
        if (!res) return // $confirm 取消
        this.publishing = false
        this.applyLayoutMeta(res.data, 'PUBLISHED')
        this.$message.success(res.msg || '发布成功，运行端已切换到新版本')
      }).catch(() => { this.publishing = false })
    },
    // ===== 事件 =====
    loadEvents() {
      if (!this.pageId) return
      listEvent({ pageNum: 1, pageSize: 500, pageId: this.pageId }).then(res => {
        this.eventList = (res.rows || []).map(e => Object.assign({}, e, { enabledBool: e.enabled !== '0' }))
      }).catch(() => { this.eventList = [] })
    },
    resolveTrigger(triggerHint) {
      if (triggerHint) {
        for (let i = 0; i < this.triggerOptions.length; i++) {
          if (this.triggerOptions[i].value === triggerHint) return triggerHint
        }
      }
      return this.triggerOptions.length ? this.triggerOptions[0].value : ''
    },
    addEventFor(field, triggerHint) {
      this.eventEditing = this.emptyEvent()
      if (field && field.vModel) this.eventEditing.targetKey = field.vModel
      this.eventEditing.trigger = this.resolveTrigger(triggerHint || '')
      if (!this.eventEditing.inlineType && this.inlineTypeOptions.length) {
        this.eventEditing.inlineType = this.inlineTypeOptions[0].value
      }
      // 若从某个字段的「值变化/点击」进入，默认名自动带出字段标签
      if (field && field.label) {
        this.eventEditing.name = field.label + (triggerHint === 'onClick' ? '-点击' : '-值变化')
      }
      this.eventDialogVisible = true
    },
    editEventRow(e) {
      this.eventEditing = Object.assign(this.emptyEvent(), e, {
        mode: e.inlineType ? 'inline' : 'action',
        enabledBool: e.enabled !== '0'
      })
      this.eventDialogVisible = true
    },
    submitEvent() {
      const e = this.eventEditing
      if (!e.name || !e.name.trim()) { this.$message.error('请填写事件名称'); return }
      if (!this.pageId) { this.$message.error('请先选择页面'); return }
      if (!e.trigger || !this.triggerOptions.some(t => t.value === e.trigger)) {
        this.$message.error('请选择后端下发的有效触发时机')
        return
      }
      let conditionJson = null
      if (e.conditionJson && String(e.conditionJson).trim()) {
        try {
          const parsed = JSON.parse(e.conditionJson)
          if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
            this.$message.error('条件 JSON 必须是 JSON 对象（不能是数组或基本类型）')
            return
          }
          conditionJson = String(e.conditionJson).trim()
        } catch (err) {
          this.$message.error('条件 JSON 语法错误：' + err.message)
          return
        }
      }
      const payload = {
        pageId: this.pageId,
        name: e.name.trim(),
        trigger: e.trigger,
        targetKey: e.targetKey ? String(e.targetKey).trim() || null : null,
        conditionJson,
        priority: e.priority != null ? e.priority : 0,
        enabled: e.enabledBool ? '1' : '0',
        actionId: null,
        inlineType: null,
        inlineTarget: null
      }
      if (e.mode === 'inline') {
        if (!e.inlineType || !this.inlineTypeOptions.some(t => t.value === e.inlineType)) {
          this.$message.error('请选择有效的内联类型（' + this.inlineTypeOptions.map(t => t.value).join(' / ') + '）')
          return
        }
        const target = e.inlineTarget ? String(e.inlineTarget).trim() : ''
        if (!target) { this.$message.error('请填写内联调用目标'); return }
        const bytes = utf8Bytes(target)
        if (this.maxInlineTargetBytes != null && bytes > this.maxInlineTargetBytes) {
          this.$message.error('内联目标超长：' + bytes + ' > ' + this.maxInlineTargetBytes + ' 字节')
          return
        }
        payload.inlineType = e.inlineType
        payload.inlineTarget = target
      } else {
        if (!e.actionId) { this.$message.error('请选择要绑定的动作'); return }
        payload.actionId = e.actionId
      }
      this.eventSaving = true
      const req = e.eventId ? editEvent(e.eventId, payload) : addEvent(payload)
      req.then(() => {
        this.eventSaving = false
        this.eventDialogVisible = false
        this.$message.success('事件已保存')
        this.loadEvents()
      }).catch(() => { this.eventSaving = false })
    },
    toggleEventEnabled(e) {
      const payload = {
        pageId: e.pageId, name: e.name, trigger: e.trigger, targetKey: e.targetKey,
        conditionJson: e.conditionJson, priority: e.priority,
        enabled: e.enabledBool ? '1' : '0', actionId: e.actionId,
        inlineType: e.inlineType, inlineTarget: e.inlineTarget
      }
      editEvent(e.eventId, payload).then(() => {
        e.enabled = e.enabledBool ? '1' : '0'
      }).catch(() => { e.enabledBool = !e.enabledBool })
    },
    deleteEventRow(e) {
      this.$confirm('确认删除事件「' + (e.name || e.eventId) + '」？', '删除确认', {
        confirmButtonText: '确定', cancelButtonText: '取消', type: 'warning'
      }).then(() => removeEvent(e.eventId)).then(() => {
        this.$message.success('已删除')
        this.loadEvents()
      }).catch(() => {})
    },
    // ===== 预览（与运行端渲染一致 + 本地事件模拟，绝不执行动作） =====
    previewContext(extra) {
      const ctx = {
        pageId: this.pageId,
        recordId: 1,
        operator: 'preview'
      }
      Object.keys(this.previewModel || {}).forEach(k => { ctx[k] = this.previewModel[k] })
      if (extra && typeof extra === 'object') {
        Object.keys(extra).forEach(k => { ctx[k] = extra[k] })
      }
      return ctx
    },
    pushPreviewLog(trigger, e, hit, reasonText) {
      const where = e.targetKey ? ('目标组件 ' + e.targetKey) : '页面级（targetKey 留空）'
      const execDesc = e.inlineType
        ? ('内联 ' + e.inlineType + ' → ' + (e.inlineTarget || '（未填目标）'))
        : (e.actionId != null ? ('绑定动作 ' + this.actionLabel(e.actionId) + ' #' + e.actionId) : '未绑定动作/内联')
      const now = new Date()
      const hh = String(now.getHours()).padStart(2, '0')
      const mm = String(now.getMinutes()).padStart(2, '0')
      const ss = String(now.getSeconds()).padStart(2, '0')
      this.previewLog.unshift({
        hit,
        time: hh + ':' + mm + ':' + ss,
        trigger: trigger + (e.priority != null ? ' · p' + e.priority : ''),
        name: e.name || ('事件 #' + (e.eventId || '?')),
        detail: (reasonText ? reasonText + '；' : '') + where + '；若真实执行将触发：' + execDesc
      })
      if (this.previewLog.length > 100) this.previewLog.length = 100
    },
    simulateEvents(trigger, targetKey, extraCtx) {
      const events = (this.eventList || []).map(e => Object.assign({}, e, {
        enabled: e.enabledBool === false ? '0' : (e.enabled || '1')
      }))
      const matched = pickEvents(events, trigger, targetKey)
      if (!matched.length) return 0
      const ctx = this.previewContext(extraCtx)
      matched.forEach(e => {
        let condInvalid = false
        if (e.conditionJson && String(e.conditionJson).trim()) {
          try {
            const c = JSON.parse(e.conditionJson)
            if (!c || typeof c !== 'object' || Array.isArray(c)) condInvalid = true
          } catch (err) { condInvalid = true }
        }
        const hit = evalCondition(e.conditionJson, ctx, this.previewAllowedFields)
        let reasonText = ''
        if (hit) {
          reasonText = e.conditionJson ? '条件成立' : '未配置条件（恒真）'
        } else if (condInvalid) {
          reasonText = '条件 JSON 非法（失败关闭）'
        } else {
          reasonText = '条件不满足或引用了白名单外字段'
        }
        this.pushPreviewLog(trigger, e, hit, reasonText)
      })
      return matched.length
    },
    openPreview() {
      this.previewModel = buildFormModel(this.serializeFields())
      this.previewLog = []
      this.previewVisible = true
      this.$nextTick(() => {
        if (this.$refs.previewForm) this.$refs.previewForm.clearValidate()
        this.simulateLoad()
      })
    },
    simulateLoad() {
      const n = this.simulateEvents('onLoad', '', {})
      if (!n) {
        this.$message.info('当前没有匹配 onLoad（页面加载）的启用事件')
      }
    },
    onPreviewInput(f, val) {
      if (!isDataField(f)) return
      this.$set(this.previewModel, f.vModel, val)
    },
    onPreviewFieldChange(f, val) {
      if (isDataField(f)) this.$set(this.previewModel, f.vModel, val)
      this.simulateEvents('onChange', f.vModel, { [f.vModel]: val })
    },
    onPreviewFieldClick(f) {
      if (!f || !f.vModel) return
      this.simulateEvents('onClick', f.vModel, {})
    },
    simulateSubmit() {
      const doSim = () => {
        const beforeCount = this.simulateEvents('beforeSubmit', '', {})
        // 预览不执行接口，afterSubmit 仅作为「保存成功后将触发的事件」展示
        const afterCount = this.simulateEvents('afterSubmit', '', {})
        if (!beforeCount && !afterCount) {
          this.$message.info('表单本地校验通过；当前未配置 beforeSubmit / afterSubmit 事件')
        } else {
          this.$message.success('表单本地校验通过；已模拟匹配 beforeSubmit ' + beforeCount + ' 条、afterSubmit ' + afterCount + ' 条（未执行真实动作）')
        }
      }
      if (this.$refs.previewForm) {
        this.$refs.previewForm.validate(valid => { if (valid) doSim() })
      } else {
        doSim()
      }
    },
    // ===== 导出 SFC =====
    openExport() {
      const conf = Object.assign({}, this.formConf, { fields: this.serializeFields() })
      try {
        // RuoYi generator 的三件套返回裸片段：makeUpHtml=template 内容、
        // makeUpJs=export default 对象、makeUpCss=CSS 文本。必须分别用
        // vueTemplate/vueScript/cssStyle 包成合法 SFC，否则导出的 .vue 无法编译。
        const template = vueTemplate(makeUpHtml(conf, 'dialog'))
        const script = vueScript(makeUpJs(conf, 'dialog'))
        const style = cssStyle(makeUpCss(conf))
        const header = [
          '<!-- 由 CustomPanel 页面设计器导出 · dialog(modal) 风格 -->',
          '<!-- 二次开发参考源码；运行时以 confJson 为准，本文件不回灌插件 -->',
          '<!-- 页面：' + (this.currentPage ? this.currentPage.pageName + '（' + this.currentPage.pageKey + '）' : '未命名') + ' -->',
          ''
        ].join('\n')
        this.exportCode = [header, template, script, style].join('\n\n')
        this.exportVisible = true
      } catch (e) {
        this.$message.error('导出失败：' + e.message)
      }
    },
    downloadSfc() {
      const blob = new Blob([this.exportCode], { type: 'text/plain;charset=utf-8' })
      const url = URL.createObjectURL(blob)
      const a = document.createElement('a')
      a.href = url
      a.download = (this.currentPage ? this.currentPage.pageKey : 'panel') + '.vue'
      document.body.appendChild(a)
      a.click()
      document.body.removeChild(a)
      URL.revokeObjectURL(url)
    }
  }
}
</script>

<style scoped>
.designer-page { display: flex; flex-direction: column; height: calc(100vh - 84px); }
.designer-toolbar { display: flex; align-items: center; justify-content: space-between; padding: 8px 14px;
  background: var(--mc-panel, #fff); border: 1px solid var(--mc-line, #e4e7ed); border-radius: 4px; margin-bottom: 8px; }
.toolbar-left, .toolbar-right { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.toolbar-label { font-size: 13px; color: var(--mc-text, #606266); font-weight: 600; }
.toolbar-meta, .limit-hint { font-size: 12px; color: var(--mc-text-dim, #909399); }
.designer-body { display: flex; flex: 1; gap: 8px; min-height: 0; }
.panel { background: var(--mc-panel, #fff); border: 1px solid var(--mc-line, #e4e7ed); border-radius: 4px; display: flex; flex-direction: column; min-height: 0; }
.panel-left { width: 240px; flex-shrink: 0; }
.panel-center { flex: 1; }
.panel-right { width: 340px; flex-shrink: 0; }
.panel-head { padding: 8px 12px; border-bottom: 1px solid var(--mc-line, #ebeef5); font-size: 13px; font-weight: 600; color: var(--mc-text, #303133); }
.canvas-hint { float: right; font-size: 11px; font-weight: 400; color: var(--mc-text-faint, #c0c4cc); }
.panel-scroll { flex: 1; min-height: 0; }
.panel-scroll-wrap { height: 100%; padding: 10px; }
.comp-group { margin-bottom: 14px; }
.comp-group-title { font-size: 12px; color: var(--mc-text-dim, #909399); margin-bottom: 8px; }
.comp-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 6px; }
.comp-item { display: flex; align-items: center; gap: 5px; padding: 7px 6px; border: 1px solid var(--mc-line, #dcdfe6);
  border-radius: 3px; font-size: 12px; cursor: grab; color: var(--mc-text, #606266); background: var(--mc-panel-2, #fafafa); }
.comp-item:hover { border-color: var(--mc-primary, #409eff); color: var(--mc-primary, #409eff); }
.comp-tip { margin-top: 10px; }
.canvas-paper { min-height: 100%; background: var(--mc-panel-2, #fafafa); border: 1px dashed var(--mc-line, #dcdfe6); border-radius: 4px; padding: 16px; }
.canvas-title { font-size: 15px; font-weight: 600; color: var(--mc-text, #303133); margin-bottom: 14px; }
.canvas-list { min-height: 120px; }
.canvas-field { position: relative; border: 1px solid transparent; border-radius: 4px; padding: 6px; margin-bottom: 6px; background: var(--mc-panel, #fff); }
.canvas-field:hover { border-color: var(--mc-text-faint, #c0c4cc); }
.canvas-field.is-active { border-color: var(--mc-primary, #409eff); box-shadow: 0 0 0 1px var(--mc-primary, #409eff) inset; }
.field-toolbar { display: flex; align-items: center; gap: 8px; font-size: 12px; color: var(--mc-text-dim, #909399); margin-bottom: 4px; }
.field-toolbar i { cursor: pointer; }
.field-toolbar i:hover { color: var(--mc-primary, #409eff); }
.drag-handle { cursor: move; }
.field-tag { flex: 1; color: var(--mc-text, #606266); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.ghost-field { opacity: 0.5; background: var(--mc-primary-light, #ecf5ff); }
.layout-placeholder { padding: 16px; border: 1px dashed var(--mc-line, #dcdfe6); border-radius: 4px; text-align: center;
  color: var(--mc-text-dim, #909399); font-size: 12px; background: var(--mc-panel-2, #fafafa); }
.canvas-empty { display: flex; flex-direction: column; align-items: center; justify-content: center;
  padding: 48px 0; color: var(--mc-text-faint, #c0c4cc); gap: 8px; font-size: 13px; }
.canvas-empty i { font-size: 32px; }
.right-tabs { flex: 1; display: flex; flex-direction: column; min-height: 0; }
.right-tabs /deep/ .el-tabs__content { flex: 1; min-height: 0; }
.right-tabs /deep/ .el-tab-pane { height: 100%; }
.prop-empty { color: var(--mc-text-dim, #909399); font-size: 12px; text-align: center; padding: 40px 10px; }
.prop-form { padding: 4px 12px 12px 4px; }
.prop-section { margin-top: 10px; padding-top: 8px; border-top: 1px dashed var(--mc-line, #ebeef5); }
.prop-section-title { font-size: 12px; color: var(--mc-text, #606266); margin-bottom: 6px; display: flex; justify-content: space-between; }
.option-row { display: flex; gap: 4px; align-items: center; margin-bottom: 4px; }
.option-row i { cursor: pointer; color: var(--mc-text-dim, #909399); }
.event-pane-head { padding: 8px 12px 0; }
.event-card { margin: 8px 12px; padding: 8px; border: 1px solid var(--mc-line, #ebeef5); border-radius: 4px; }
.event-card-head { display: flex; align-items: center; gap: 8px; }
.event-name { flex: 1; font-size: 13px; color: var(--mc-text, #303133); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.event-card-head i { cursor: pointer; color: var(--mc-text-dim, #909399); }
.event-card-head i:hover { color: var(--mc-primary, #409eff); }
.event-card-meta { display: flex; gap: 6px; align-items: center; margin-top: 6px; font-size: 11px; color: var(--mc-text-dim, #909399); flex-wrap: wrap; }
.cond-flag { font-size: 11px; color: var(--mc-primary, #409eff); cursor: help; }
.form-tip { font-size: 12px; color: var(--mc-text-dim, #909399); margin-top: 4px; line-height: 1.5; }
.inline-unit-tip { font-size: 12px; color: var(--mc-text-dim, #909399); margin-left: 8px; }
.export-tip, .export-code { margin-bottom: 10px; }
.preview-sim-bar { display: flex; align-items: center; gap: 6px; margin: 8px 0; }
.preview-log-box { border: 1px solid var(--mc-line, #ebeef5); border-radius: 4px; max-height: 230px; overflow: auto; background: var(--mc-panel-2, #fafafa); }
.preview-log-title { padding: 6px 10px; font-size: 12px; font-weight: 600; color: var(--mc-text, #303133); border-bottom: 1px solid var(--mc-line, #ebeef5); }
.preview-log-empty { padding: 16px 10px; font-size: 12px; color: var(--mc-text-dim, #909399); text-align: center; }
.preview-log-item { padding: 6px 10px; border-bottom: 1px dashed var(--mc-line, #ebeef5); font-size: 12px; color: var(--mc-text, #303133); }
.preview-log-item .el-tag { margin-right: 6px; }
.log-time { color: var(--mc-text-faint, #c0c4cc); margin-right: 6px; font-family: monospace; }
.log-trigger { color: var(--mc-primary, #409eff); margin-right: 6px; font-size: 11px; }
.log-name { font-weight: 600; }
.log-detail { color: var(--mc-text-dim, #909399); margin-top: 2px; word-break: break-all; }
.preview-footer { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.preview-foot-tip { font-size: 12px; color: var(--mc-text-dim, #909399); text-align: left; line-height: 1.4; }
</style>
